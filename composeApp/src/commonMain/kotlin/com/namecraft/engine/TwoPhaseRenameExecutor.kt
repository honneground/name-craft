package com.namecraft.engine

import com.namecraft.model.ActivityLogEntry
import com.namecraft.model.ExecutionResult
import com.namecraft.model.LogLevel
import com.namecraft.model.PreviewItem
import com.namecraft.model.RenameMapping
import com.namecraft.model.UndoBatch

interface RenameOperations {
    suspend fun rename(itemRef: String, newName: String): Result<String>
    suspend fun exists(itemRef: String): Boolean
    suspend fun resolveChildRef(parentRef: String, name: String): String?
    suspend fun parentRefOf(itemRef: String): String?
}

/**
 * Safe two-phase rename engine.
 *
 * Phase 1 moves every changed entry inside a parent directory to a unique temporary name.
 * Phase 2 moves each staged entry to its target name.
 *
 * This handles cyclic swaps (`a.jpg <-> b.jpg`) and case-only renames (`Foo.jpg -> foo.jpg`)
 * safely across case-insensitive filesystems such as Windows NTFS and macOS APFS.
 *
 * Forward batches process deepest directories first so children rename cleanly before parents.
 * Undo batches process shallowest directories first so renamed parents are restored before children.
 */
object TwoPhaseRenameExecutor {

    suspend fun execute(
        items: List<PreviewItem>,
        ops: RenameOperations,
        rootLabel: String,
        token: String,
        nowMillis: Long,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): ExecutionResult {
        val changed = items.filter { it.isChanged && !it.hasBlockingIssue }
        if (changed.isEmpty()) {
            return ExecutionResult(
                totalAttempted = 0,
                succeeded = 0,
                failed = 0,
                skipped = 0,
                undoBatch = null,
                logs = emptyList(),
            )
        }

        val logs = mutableListOf<ActivityLogEntry>()
        val mappings = mutableListOf<RenameMapping>()
        var succeeded = 0
        var failed = 0
        var processed = 0
        var tempSeq = 0
        val total = changed.size

        // Group by parent, deepest first so renaming a parent directory never breaks child refs.
        val groups = changed
            .groupBy { it.item.parentRef }
            .entries
            .sortedByDescending { entry -> entry.value.maxOf { it.item.depth } }

        for ((parentRef, group) in groups) {
            data class Staged(
                val preview: PreviewItem,
                val tempName: String,
                val tempRef: String,
            )

            val stagedList = ArrayList<Staged>(group.size)

            // Phase 1: move each item to a unique temporary name.
            for (preview in group) {
                val tempName = "__nc_tmp_${token}_${tempSeq++}"
                val result = ops.rename(preview.item.platformRef, tempName)
                result.fold(
                    onSuccess = { tempRef ->
                        stagedList += Staged(preview, tempName, tempRef)
                    },
                    onFailure = { error ->
                        failed++
                        processed++
                        logs += ActivityLogEntry(
                            id = "${nowMillis}_p1_${processed}",
                            timestampMillis = nowMillis,
                            level = LogLevel.ERROR,
                            sourceName = preview.item.name,
                            targetName = preview.newName,
                            message = "Stage failed: ${error.message ?: error::class.simpleName}",
                        )
                        onProgress(processed, total)
                    },
                )
            }

            // Phase 2: move each staged item to its final target name.
            for (staged in stagedList) {
                val preview = staged.preview
                val result = ops.rename(staged.tempRef, preview.newName)
                result.fold(
                    onSuccess = { finalRef ->
                        succeeded++
                        processed++
                        mappings += RenameMapping(
                            oldRef = preview.item.platformRef,
                            newRef = finalRef,
                            oldName = preview.item.name,
                            newName = preview.newName,
                            parentRef = parentRef,
                            depth = preview.item.depth,
                            isDirectory = preview.item.isDirectory,
                        )
                        logs += ActivityLogEntry(
                            id = "${nowMillis}_ok_${processed}",
                            timestampMillis = nowMillis,
                            level = LogLevel.SUCCESS,
                            sourceName = preview.item.name,
                            targetName = preview.newName,
                            message = "Renamed successfully",
                        )
                    },
                    onFailure = { error ->
                        failed++
                        processed++
                        // Attempt immediate rollback to original name.
                        val rollback = ops.rename(staged.tempRef, preview.item.name)
                        val rollbackNote = rollback.fold(
                            onSuccess = { "reverted to original name" },
                            onFailure = { "rollback also failed (temp name: ${staged.tempName})" },
                        )
                        logs += ActivityLogEntry(
                            id = "${nowMillis}_p2_${processed}",
                            timestampMillis = nowMillis,
                            level = LogLevel.ERROR,
                            sourceName = preview.item.name,
                            targetName = preview.newName,
                            message = "Rename failed: ${error.message ?: error::class.simpleName} ($rollbackNote)",
                        )
                    },
                )
                onProgress(processed, total)
            }
        }

        val undoBatch = if (mappings.isNotEmpty()) {
            UndoBatch(
                id = "undo_${token}",
                timestampMillis = nowMillis,
                rootLabel = rootLabel,
                mappings = mappings,
            )
        } else {
            null
        }

        return ExecutionResult(
            totalAttempted = total,
            succeeded = succeeded,
            failed = failed,
            skipped = 0,
            undoBatch = undoBatch,
            logs = logs,
        )
    }

    suspend fun undo(
        batch: UndoBatch,
        ops: RenameOperations,
        token: String,
        nowMillis: Long,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): ExecutionResult {
        val logs = mutableListOf<ActivityLogEntry>()
        var succeeded = 0
        var failed = 0
        var skipped = 0
        var processed = 0
        var tempSeq = 0
        val total = batch.mappings.size

        // Track renamed directory refs so child paths resolve cleanly after their parent is restored.
        val restoredDirMap = HashMap<String, String>()

        // Shallowest first so parent folders are restored before their children.
        val groups = batch.mappings
            .groupBy { it.depth to it.parentRef }
            .entries
            .sortedBy { it.key.first }

        for ((_, mappings) in groups) {
            data class Pending(
                val mapping: RenameMapping,
                val currentRef: String,
            )

            val pendingList = mutableListOf<Pending>()
            for (mapping in mappings) {
                val resolvedParent = restoredDirMap[mapping.parentRef]
                val candidateRef = if (resolvedParent != null) {
                    ops.resolveChildRef(resolvedParent, mapping.newName) ?: mapping.newRef
                } else {
                    mapping.newRef
                }

                if (ops.exists(candidateRef)) {
                    pendingList += Pending(mapping, candidateRef)
                } else {
                    skipped++
                    processed++
                    logs += ActivityLogEntry(
                        id = "${nowMillis}_skip_${processed}",
                        timestampMillis = nowMillis,
                        level = LogLevel.WARNING,
                        sourceName = mapping.newName,
                        targetName = mapping.oldName,
                        message = "Skipped: item was moved or deleted externally",
                    )
                    onProgress(processed, total)
                }
            }

            data class Staged(
                val pending: Pending,
                val tempName: String,
                val tempRef: String,
            )

            val stagedList = ArrayList<Staged>(pendingList.size)
            for (pending in pendingList) {
                val tempName = "__nc_undo_${token}_${tempSeq++}"
                ops.rename(pending.currentRef, tempName).fold(
                    onSuccess = { tempRef ->
                        stagedList += Staged(pending, tempName, tempRef)
                    },
                    onFailure = { error ->
                        failed++
                        processed++
                        logs += ActivityLogEntry(
                            id = "${nowMillis}_u1_${processed}",
                            timestampMillis = nowMillis,
                            level = LogLevel.ERROR,
                            sourceName = pending.mapping.newName,
                            targetName = pending.mapping.oldName,
                            message = "Undo stage failed: ${error.message ?: error::class.simpleName}",
                        )
                        onProgress(processed, total)
                    },
                )
            }

            for (staged in stagedList) {
                val mapping = staged.pending.mapping
                ops.rename(staged.tempRef, mapping.oldName).fold(
                    onSuccess = { restoredRef ->
                        succeeded++
                        processed++
                        if (mapping.isDirectory) {
                            restoredDirMap[mapping.newRef] = restoredRef
                        }
                        logs += ActivityLogEntry(
                            id = "${nowMillis}_uok_${processed}",
                            timestampMillis = nowMillis,
                            level = LogLevel.SUCCESS,
                            sourceName = mapping.newName,
                            targetName = mapping.oldName,
                            message = "Restored original name",
                        )
                    },
                    onFailure = { error ->
                        failed++
                        processed++
                        val revert = ops.rename(staged.tempRef, mapping.newName)
                        val note = revert.fold(
                            onSuccess = { "left as current name" },
                            onFailure = { "temp name: ${staged.tempName}" },
                        )
                        logs += ActivityLogEntry(
                            id = "${nowMillis}_u2_${processed}",
                            timestampMillis = nowMillis,
                            level = LogLevel.ERROR,
                            sourceName = mapping.newName,
                            targetName = mapping.oldName,
                            message = "Undo failed: ${error.message ?: error::class.simpleName} ($note)",
                        )
                    },
                )
                onProgress(processed, total)
            }
        }

        return ExecutionResult(
            totalAttempted = total,
            succeeded = succeeded,
            failed = failed,
            skipped = skipped,
            undoBatch = null,
            logs = logs,
        )
    }
}

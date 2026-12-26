package com.namecraft.engine

import com.namecraft.model.Destination
import com.namecraft.model.ExecutionResult
import com.namecraft.model.LogLevel
import com.namecraft.model.PreviewItem
import com.namecraft.model.RenameMapping
import com.namecraft.model.UndoBatch

/**
 * Copies or moves files to another folder under their new names. Moves are journaled and can be
 * undone; copies leave the originals alone, and are never deleted again.
 */
object TransferExecutor {
    suspend fun execute(
        items: List<PreviewItem>,
        destination: Destination,
        keepOriginals: Boolean,
        ops: FileChangeOperations,
        rootLabel: String,
        token: String,
        nowMillis: Long,
        journal: RenameJournal = RenameJournal.None,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): ExecutionResult {
        val batchItems = items.filter { it.isChanged && !it.hasBlockingIssue && !it.isExcluded && !it.item.isDirectory }
        val batch = UndoBatch(
            id = "undo_$token",
            timestampMillis = nowMillis,
            rootLabel = rootLabel,
            mappings = batchItems.map {
                RenameMapping(
                    oldRef = it.item.platformRef,
                    newRef = it.item.platformRef,
                    oldName = it.item.name,
                    newName = it.item.name,
                    parentRef = it.item.parentRef,
                    depth = it.item.depth,
                    isDirectory = false,
                    before = if (it.change == null) null else ops.read(it.item.platformRef),
                    movedTo = destination.ref,
                )
            },
        )
        if (!keepOriginals) journal.begin(batch)

        val logs = LogCollector(token, nowMillis)
        val mappings = mutableListOf<RenameMapping>()
        var succeeded = 0
        batchItems.forEachIndexed { i, entry ->
            val target = "${destination.label}/${entry.newName}"
            val result = if (keepOriginals) {
                ops.copy(entry.item.platformRef, destination.ref, entry.newName)
            } else {
                journal.attempt(i, entry.newName)
                ops.move(entry.item.platformRef, destination.ref, entry.newName)
                    .onSuccess { journal.moved(i, entry.newName, it) }
                    .onFailure { journal.notMoved(i) }
            }
            result.onSuccess { ref ->
                succeeded++
                mappings += batch.mappings[i].copy(newRef = ref, newName = entry.newName)
                logs.add(LogLevel.SUCCESS, entry.item.name, target, if (keepOriginals) "Copied" else "Moved")
                val change = entry.change
                val state = if (change == null) null else ops.read(ref)
                if (change != null) {
                    val failure = if (state == null) "it cannot be read" else ops.write(ref, change.applyTo(state)).exceptionOrNull()?.message
                    if (failure != null) logs.add(LogLevel.WARNING, entry.item.name, target, "Date and attributes not changed: $failure")
                }
            }.onFailure {
                logs.add(LogLevel.ERROR, entry.item.name, target, "${if (keepOriginals) "Copy" else "Move"} failed: ${it.message} (left where it was)")
            }
            onProgress(i + 1, batchItems.size)
        }
        return ExecutionResult(
            totalAttempted = batchItems.size,
            succeeded = succeeded,
            failed = batchItems.size - succeeded,
            skipped = 0,
            undoBatch = if (keepOriginals || mappings.isEmpty()) null else batch.copy(mappings = mappings),
            logs = logs.entries,
        )
    }

    /** Moves everything back. What could not be moved stays in the returned batch. */
    suspend fun undo(
        batch: UndoBatch,
        ops: FileChangeOperations,
        exists: suspend (String) -> Boolean,
        token: String,
        nowMillis: Long,
        journal: RenameJournal = RenameJournal.None,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): ExecutionResult {
        journal.begin(batch)
        val logs = LogCollector(token, nowMillis)
        val remaining = mutableListOf<RenameMapping>()
        var succeeded = 0
        var skipped = 0
        batch.mappings.forEachIndexed { i, mapping ->
            if (!exists(mapping.newRef)) {
                skipped++
                logs.add(LogLevel.WARNING, mapping.newName, mapping.oldName, "Skipped: item was moved or deleted externally")
            } else {
                journal.attempt(i, mapping.oldName)
                val back = if (mapping.newRef == mapping.oldRef) Result.success(mapping.newRef)
                else ops.move(mapping.newRef, mapping.parentRef, mapping.oldName)
                back.onSuccess { ref ->
                    journal.moved(i, mapping.oldName, ref)
                    succeeded++
                    mapping.before?.let { ops.write(ref, it) }
                    logs.add(LogLevel.SUCCESS, mapping.newName, mapping.oldName, "Moved back")
                }.onFailure {
                    journal.notMoved(i)
                    remaining += mapping
                    logs.add(LogLevel.ERROR, mapping.newName, mapping.oldName, "Undo failed: ${it.message}")
                }
            }
            onProgress(i + 1, batch.mappings.size)
        }
        return ExecutionResult(
            totalAttempted = batch.mappings.size,
            succeeded = succeeded,
            failed = remaining.size,
            skipped = skipped,
            undoBatch = if (remaining.isEmpty()) null else batch.copy(mappings = remaining),
            logs = logs.entries,
        )
    }
}

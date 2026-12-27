package com.namecraft.engine

import com.namecraft.model.ExecutionResult
import com.namecraft.model.LogLevel
import com.namecraft.model.MadeFolder
import com.namecraft.model.RenameMapping
import com.namecraft.model.UndoBatch
import kotlinx.coroutines.CancellationException

/**
 * Copies or moves files to another folder under their new names, and can be interrupted anywhere:
 * by the user, a crash, a power cut or an unplugged drive.
 *
 * A file that has to be copied is written to a part file, compared with its original byte by byte,
 * and only then given its final name. An original is deleted last. So at any moment at least one
 * complete copy of every file exists, and the final name never belongs to half a file.
 *
 * After an interruption the journal says what was going on, but only the disk is believed: whatever
 * is found there is compared before anything is deleted. A comparison that was interrupted goes on
 * where it was, as long as neither file has changed since.
 */
class TransferRunner(
    private val job: TransferJob,
    private val ops: TransferOperations,
    private val journal: TransferJournal,
    /** Null where dates and attributes cannot be changed. */
    private val states: FileChangeOperations?,
    nowMillis: Long,
    /** What an interrupted run has recorded; null for a new job. */
    earlier: TransferRecord? = null,
    private val isPaused: () -> Boolean = { false },
    private val onProgress: (done: Int, total: Int, part: Float) -> Unit = { _, _, _ -> },
) {
    private class Paused : Exception()
    private class Gone : Exception("the item no longer exists")
    private class Unreachable(cause: Throwable) : Exception(cause.message, cause)

    private val steps: MutableList<TransferStep?> = earlier?.steps?.toMutableList() ?: MutableList(job.entries.size) { null }
    private val checks = earlier?.checks.orEmpty().toMutableMap()
    private val isResumed = earlier != null
    private val logs = LogCollector("${job.id}_$nowMillis", nowMillis)
    private val namesFound = HashMap<String, Set<String>>()
    private val madeFolders = earlier?.madeFolders.orEmpty().toMutableList()
    /** The folders that entries go to, by their path in lower case. */
    private val folders = HashMap<String, String>()

    val total get() = job.entries.size
    private val settled get() = steps.count { it?.state?.isSettled == true }

    /** Why items are left when [run] returns with some. */
    var interruption: String? = null
        private set

    val isComplete get() = settled == total

    /** Returns when everything is settled, or when it was paused or cannot go on for now. */
    suspend fun run() {
        interruption = null
        var unreachable = 0
        try {
            for (i in job.entries.indices) {
                if (steps[i]?.state?.isSettled == true) continue
                if (isPaused()) throw Paused()
                report(0f)
                try {
                    settle(i) { transfer(i) }
                    unreachable = 0
                } catch (e: Unreachable) {
                    // One lost folder does not hold up the others, a lost drive does.
                    interruption = "\"${job.entries[i].sourceName}\": the folder cannot be reached"
                    if (++unreachable == 3) return
                }
            }
            if (isComplete) removeEmptyFolders()
        } catch (_: Paused) {
            interruption = null
        } finally {
            report(0f)
        }
    }

    /** Ends the job here: what is under way is finished or taken back, the rest stays where it is. */
    suspend fun stop() {
        for (i in job.entries.indices) {
            val step = steps[i]
            if (step?.state?.isSettled == true) continue
            if (step == null) {
                mark(i, TransferState.LEFT)
                continue
            }
            try {
                settle(i) {
                    val entry = placed(i, create = false) ?: return@settle mark(i, TransferState.LEFT)
                    val source = ops.stat(entry.sourceRef)
                    if (source == null) mustBeReachable(entry.sourceFolderRef)
                    val found = locate(i, entry, source)
                    if (found.landed != null) {
                        finish(i, entry, found.landed, source)
                    } else {
                        found.part?.let { ops.delete(it, entry.folderRef) }
                        mark(i, TransferState.LEFT)
                    }
                }
            } catch (_: Unreachable) {
                val entry = job.entries[i]
                logs.add(
                    LogLevel.WARNING, entry.sourceName, target(entry),
                    "The folder cannot be reached. A file named ${job.partName(i)} may be left in it; it can be deleted.",
                )
                mark(i, TransferState.LEFT)
            }
        }
        removeEmptyFolders()
    }

    /** The entry with the folder it really goes to; null when that does not exist and is not to be made. */
    private suspend fun placed(i: Int, create: Boolean): TransferEntry? {
        val entry = job.entries[i]
        if (entry.subfolder.isEmpty()) return entry
        var at = entry.folderRef
        var path = at
        for (wanted in entry.subfolder.split('/')) {
            path += "/" + wanted.lowercase()
            at = folders[path] ?: run {
                val names = ops.namesIn(at) ?: throw Unreachable(Exception("the folder cannot be read"))
                val name = TargetFolders.nameIn(names, wanted)
                if (name == null) {
                    if (!create) return null
                    val parent = at
                    // Recorded afterwards: a folder that nobody remembers is better than one that was never ours.
                    ops.createFolder(parent, wanted).also { MadeFolder(it, parent).let { made -> journal.made(made); madeFolders += made } }
                } else {
                    ops.subfolder(at, name) ?: throw Exception("\"$name\" is not a folder")
                }
            }.also { folders[path] = it }
        }
        return entry.copy(folderRef = at)
    }

    /** Those that were made for files which did not get there, or have left again. */
    private suspend fun removeEmptyFolders() {
        for (made in (job.undo?.madeFolders ?: madeFolders).asReversed()) {
            try {
                ops.removeEmptyFolder(made.ref, made.parentRef)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // An empty folder does no harm.
            }
        }
    }

    /** Runs [block] and turns its failure into the end of this entry, unless the drive is just away. */
    private suspend fun settle(i: Int, block: suspend () -> Unit) {
        val entry = job.entries[i]
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Paused) {
            throw e
        } catch (e: Unreachable) {
            throw e
        } catch (e: Gone) {
            mark(i, TransferState.GONE)
            logs.add(LogLevel.WARNING, entry.sourceName, target(entry), "Skipped: ${e.message}")
        } catch (e: Exception) {
            if (ops.namesIn(entry.folderRef) == null || ops.namesIn(entry.sourceFolderRef) == null) throw Unreachable(e)
            val isThere = ops.stat(entry.sourceRef) != null
            // It has moved and only the record of it is missing: finding that out is for the next run.
            if (!isThere && steps[i]?.state == TransferState.THERE) throw e
            // Without its original a part is all that is left of a file.
            if (isThere) {
                val folder = runCatching { placed(i, create = false) }.getOrNull()?.folderRef
                if (folder != null) ops.child(folder, job.partName(i))?.let { ops.delete(it, folder) }
            }
            mark(i, TransferState.FAILED)
            logs.add(LogLevel.ERROR, entry.sourceName, target(entry), "${verb()} failed: ${e.message}" + if (isThere) " (left where it was)" else "")
        }
    }

    private suspend fun transfer(i: Int) {
        val planned = job.entries[i]
        var source = ops.stat(planned.sourceRef)
        if (source == null) mustBeReachable(planned.sourceFolderRef)
        if (planned.stays) return if (source == null) throw Gone() else finish(i, planned, planned.sourceRef, null)
        // Without the file there is no need for a new folder.
        val entry = placed(i, create = source != null) ?: throw Gone()
        // Only its date had to come back.
        if (job.undo?.mappings?.get(i)?.let { it.newRef == it.oldRef } == true) return finish(i, entry, entry.sourceRef, null)

        val found = if (isResumed || steps[i] != null) locate(i, entry, source) else Found()
        var landed = found.landed
        if (landed == null) {
            if (source == null) throw Gone()
            if (job.kind.removesOriginals && found.part == null) {
                mark(i, TransferState.DIRECT)
                landed = ops.moveDirectly(entry.sourceRef, entry.sourceFolderRef, entry.folderRef, entry.name)
                if (landed != null) source = null
            }
        }
        finish(i, entry, landed ?: copy(i, entry, found.part), source)
    }

    private class Found(val landed: String? = null, val part: String? = null)

    /** Looks for what an interrupted run has left. [Found.landed] equals the original, if that still exists. */
    private suspend fun locate(i: Int, entry: TransferEntry, source: FileStamp?): Found {
        val names = namesFound.getOrPut(entry.folderRef) {
            ops.namesIn(entry.folderRef) ?: throw Unreachable(Exception("the folder cannot be read"))
        }
        suspend fun named(name: String) = if (name in names) ops.child(entry.folderRef, name) else null

        val part = named(job.partName(i))
        val recorded = steps[i]?.takeIf { it.state == TransferState.THERE }?.ref?.takeIf { ops.stat(it) != null }
        val final = recorded ?: named(entry.name)
        if (source != null) {
            // A file of that name is only ours when the part has become it.
            val isOurs = part == null && final != null && steps[i]?.state in listOf(TransferState.WHOLE, TransferState.THERE)
            return if (final != null && isOurs && isSame(i, entry.sourceRef, final)) Found(landed = final) else Found(part = part)
        }

        // The original is gone, so this is the file itself.
        if (part != null) {
            if (steps[i]?.state != TransferState.WHOLE) {
                throw Exception("the original is gone and its copy was not checked yet. It is still there as ${job.partName(i)}")
            }
            return Found(landed = ops.publish(part, entry.folderRef, entry.name))
        }
        if (final != null && (recorded != null || isLikely(final, entry))) return Found(landed = final)
        // Some systems move first and rename then.
        if (steps[i]?.state == TransferState.DIRECT && entry.name != entry.sourceName) {
            val moved = named(entry.sourceName)
            if (moved != null && isLikely(moved, entry)) return Found(landed = ops.publish(moved, entry.folderRef, entry.name))
        }
        return Found()
    }

    private suspend fun isLikely(ref: String, entry: TransferEntry) = entry.size < 0 || ops.stat(ref)?.size.let { it == null || it == entry.size }

    /** Writes the part file or the rest of it, checks it, and gives it its final name. */
    private suspend fun copy(i: Int, entry: TransferEntry, found: String?): String {
        var part = found
        while (true) {
            val before = ops.stat(entry.sourceRef) ?: throw Gone()
            var offset = 0L
            val isContinued = part != null
            // Has to be found out now, since sealing sets the date again.
            if (part == null || checks[i]?.copy != ops.stat(part)) checks.remove(i)
            if (part == null) {
                mark(i, TransferState.COPYING)
                part = ops.createPart(entry.folderRef, job.partName(i))
            } else {
                offset = minOf(ops.stat(part)?.size ?: 0L, before.size ?: 0L)
            }
            val isWhole = try {
                // A complete part may be read-only by now, like its original.
                if (!isContinued || offset != before.size) {
                    checks.remove(i)
                    write(i, entry, part, offset, before.size)
                }
                ops.seal(entry.sourceRef, part)
                isSame(i, entry.sourceRef, part)
            } catch (_: NotResumableException) {
                false
            }
            if (isWhole) break
            ops.delete(part, entry.folderRef)
            part = null
            // What an earlier run has written may be damaged. A fresh copy has no excuse.
            if (!isContinued) {
                throw Exception(if (ops.stat(entry.sourceRef) != before) "the file changed meanwhile" else "the copy is not the same as the original")
            }
        }
        mark(i, TransferState.WHOLE)
        return ops.publish(part, entry.folderRef, entry.name)
    }

    private suspend fun write(i: Int, entry: TransferEntry, part: String, offset: Long, size: Long?) {
        val writer = ops.openWriter(entry.sourceRef, part, offset)
        try {
            var at = offset
            var saved = offset
            while (true) {
                val count = writer.copy(BLOCK)
                if (count == 0) break
                at += count
                if (size != null && size > 0) report(at.toFloat() / size / 2)
                if (isPaused()) {
                    writer.commit()
                    journal.written(i, at)
                    throw Paused()
                }
                if (at - saved >= ops.checkpointAfter(saved)) {
                    writer.commit()
                    journal.written(i, at)
                    saved = at
                }
            }
            writer.commit()
        } finally {
            writer.close()
        }
    }

    private suspend fun isSame(i: Int, first: String, second: String): Boolean {
        val source = ops.stat(first)
        val copy = ops.stat(second)
        val size = source?.size
        if (size != null && copy?.size != null && size != copy.size) return false
        var at = checks[i]?.takeIf { size != null && it.source == source && it.copy == copy }?.same ?: 0L
        if (at > 0 && at == size) return true
        var saved = at
        suspend fun remember() {
            if (at == saved || size == null || copy == null) return
            val check = TransferCheck(at, source, copy)
            journal.checked(i, check)
            checks[i] = check
            saved = at
        }

        val comparison = ops.openComparison(first, second, at)
        try {
            while (true) {
                val count = comparison.next(BLOCK)
                if (count == 0) remember()
                if (count <= 0) return count == 0
                at += count
                if (size != null && size > 0) report(0.5f + at.toFloat() / size / 2)
                if (isPaused()) {
                    remember()
                    throw Paused()
                }
                if (at - saved >= CHECKED) remember()
            }
        } finally {
            comparison.close()
        }
    }

    /** [landed] was just compared with the original, which is still as [source] says; null when it is gone. */
    private suspend fun finish(i: Int, entry: TransferEntry, landed: String, source: FileStamp?) {
        mark(i, TransferState.THERE, landed, entry.folderRef)
        if (job.kind.removesOriginals && source != null) {
            try {
                if (ops.stat(entry.sourceRef) != source) throw Exception("the file changed meanwhile")
                ops.delete(entry.sourceRef, entry.sourceFolderRef)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                // Both or none: as long as the original stays, there should not be a second one.
                if (ops.stat(entry.sourceRef) != null) ops.delete(landed, entry.folderRef)
                throw e
            }
        }
        val change = entry.change
        if (change != null && states != null) {
            val now = states.read(landed)
            val failure = if (now == null) "it cannot be read" else states.write(landed, change.applyTo(now)).exceptionOrNull()?.message
            if (failure != null) logs.add(LogLevel.WARNING, entry.sourceName, target(entry), "Date and attributes not changed: $failure")
        }
        mark(i, TransferState.DONE, landed, entry.folderRef)
        logs.add(LogLevel.SUCCESS, entry.sourceName, target(entry), done())
    }

    private suspend fun mustBeReachable(folderRef: String) {
        if (ops.namesIn(folderRef) == null) throw Unreachable(Exception("the folder cannot be read"))
    }

    private suspend fun mark(i: Int, state: TransferState, ref: String = "", folderRef: String = "") {
        val step = TransferStep(i, state, ref, if (folderRef == job.entries[i].folderRef) "" else folderRef)
        // Without a record of it the next step must not happen.
        journal.mark(step)
        steps[i] = step
    }

    private fun report(part: Float) = onProgress(settled, total, part.coerceIn(0f, 1f))

    private fun target(entry: TransferEntry) = if (job.kind == TransferKind.UNDO) entry.name else listOf(job.destinationLabel, entry.subfolder, entry.name).filter { it.isNotEmpty() }.joinToString("/")

    private fun verb() = when (job.kind) {
        TransferKind.COPY -> "Copy"
        TransferKind.MOVE -> "Move"
        TransferKind.UNDO -> "Undo"
    }

    private fun done() = when (job.kind) {
        TransferKind.COPY -> "Copied"
        TransferKind.MOVE -> "Moved"
        TransferKind.UNDO -> "Moved back"
    }

    /** What the job has come to, earlier runs included. The logs are those of this run. */
    fun result(): ExecutionResult {
        fun count(vararg wanted: TransferState) = steps.count { it?.state in wanted }
        val undo = when (job.kind) {
            TransferKind.COPY -> null
            TransferKind.MOVE -> UndoBatch(
                id = "undo_${job.id}",
                timestampMillis = job.timestampMillis,
                rootLabel = job.rootLabel,
                mappings = job.entries.mapIndexedNotNull { i, entry ->
                    val step = steps[i]?.takeIf { it.state == TransferState.DONE } ?: return@mapIndexedNotNull null
                    RenameMapping(
                        oldRef = entry.sourceRef,
                        newRef = step.ref,
                        oldName = entry.sourceName,
                        newName = entry.name,
                        parentRef = entry.sourceFolderRef,
                        depth = entry.depth,
                        isDirectory = false,
                        before = entry.before,
                        movedTo = step.folderRef.ifEmpty { entry.folderRef },
                    )
                },
                madeFolders = madeFolders.toList(),
            )
            TransferKind.UNDO -> job.undo?.let { batch ->
                batch.copy(mappings = batch.mappings.filterIndexed { i, _ -> steps[i]?.state != TransferState.DONE && steps[i]?.state != TransferState.GONE })
            }
        }
        return ExecutionResult(
            totalAttempted = total,
            succeeded = count(TransferState.DONE),
            failed = count(TransferState.FAILED),
            skipped = count(TransferState.GONE, TransferState.LEFT),
            undoBatch = undo?.takeIf { it.mappings.isNotEmpty() },
            logs = logs.entries,
        )
    }

    private companion object {
        const val BLOCK = 4 * 1024 * 1024
        const val CHECKED = 256L * 1024 * 1024
    }
}

package com.namecraft.engine

import com.namecraft.model.UndoBatch
import com.namecraft.platform.AppendLog
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Write-ahead record of a running batch. If the process dies halfway, [JournalRecovery] uses it to
 * work out where every file ended up, so nothing is stranded under a temporary name.
 */
interface RenameJournal {
    /** Must be durable before any file is touched; throws when it cannot be written. */
    suspend fun begin(batch: UndoBatch)
    suspend fun attempt(entry: Int, toName: String)
    suspend fun moved(entry: Int, toName: String, ref: String)
    suspend fun notMoved(entry: Int)

    object None : RenameJournal {
        override suspend fun begin(batch: UndoBatch) = Unit
        override suspend fun attempt(entry: Int, toName: String) = Unit
        override suspend fun moved(entry: Int, toName: String, ref: String) = Unit
        override suspend fun notMoved(entry: Int) = Unit
    }
}

@Serializable
private data class JournalStep(
    val entry: Int,
    val state: String,
    val to: String = "",
    val ref: String = "",
)

private const val STATE_ATTEMPT = "try"
private const val STATE_MOVED = "ok"
private const val STATE_NOT_MOVED = "no"

private val journalJson = Json { ignoreUnknownKeys = true }

class LogRenameJournal(private val log: AppendLog) : RenameJournal {
    override suspend fun begin(batch: UndoBatch) = log.append(journalJson.encodeToString(batch))

    override suspend fun attempt(entry: Int, toName: String) =
        write(JournalStep(entry, STATE_ATTEMPT, to = toName))

    override suspend fun moved(entry: Int, toName: String, ref: String) =
        write(JournalStep(entry, STATE_MOVED, to = toName, ref = ref))

    override suspend fun notMoved(entry: Int) = write(JournalStep(entry, STATE_NOT_MOVED))

    private suspend fun write(step: JournalStep) {
        // Once files are moving, stopping because the log is unwritable (disk full) would do more
        // harm than finishing the batch without it.
        runCatching { log.append(journalJson.encodeToString(step)) }
    }
}

object JournalRecovery {
    /**
     * Replays a leftover journal and returns the entries that are not at their original location,
     * as a batch that a regular undo can restore. Reads the disk but never changes it.
     */
    suspend fun recover(lines: List<String>, ops: RenameOperations): UndoBatch? {
        val batch = lines.firstOrNull()?.let { decode<UndoBatch>(it) } ?: return null
        val current = batch.mappings.toMutableList()
        var unresolved: JournalStep? = null

        for (line in lines.drop(1)) {
            // A torn line can only be the one being written when the process died.
            val step = decode<JournalStep>(line) ?: break
            if (step.entry !in current.indices) continue
            when (step.state) {
                STATE_ATTEMPT -> unresolved = step
                STATE_MOVED -> {
                    current[step.entry] = current[step.entry].copy(newRef = step.ref, newName = step.to)
                    unresolved = null
                }
                STATE_NOT_MOVED -> unresolved = null
            }
        }

        // The last rename may or may not have reached the disk, so ask the disk.
        unresolved?.let { step ->
            val entry = current[step.entry]
            if (!ops.exists(entry.newRef)) {
                val ref = ops.resolveChildRef(entry.parentRef, step.to)
                if (ref != null && ops.exists(ref)) {
                    current[step.entry] = entry.copy(newRef = ref, newName = step.to)
                }
            }
        }

        // Bringing back a date that never changed does no harm.
        val displaced = current.filter { it.newRef != it.oldRef || it.newName != it.oldName || it.before != null }
        return if (displaced.isEmpty()) null else batch.copy(mappings = displaced)
    }

    private inline fun <reified T> decode(line: String): T? =
        runCatching { journalJson.decodeFromString<T>(line) }.getOrNull()
}

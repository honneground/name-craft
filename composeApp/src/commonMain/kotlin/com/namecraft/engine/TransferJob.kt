package com.namecraft.engine

import com.namecraft.model.Destination
import com.namecraft.model.PreviewItem
import com.namecraft.model.FileState
import com.namecraft.model.StateChange
import com.namecraft.model.UndoBatch
import com.namecraft.platform.AppendLog
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class TransferKind(val removesOriginals: Boolean) {
    COPY(false),
    MOVE(true),
    /** Moves the files of an earlier batch back. */
    UNDO(true),
}

@Serializable
data class TransferEntry(
    val sourceRef: String,
    val sourceName: String,
    val sourceFolderRef: String,
    val folderRef: String,
    val name: String,
    val depth: Int = 0,
    val size: Long = -1,
    val change: StateChange? = null,
    /** Dates and attributes as they were, to bring them back. */
    val before: FileState? = null,
)

/** Everything needed to carry on with a transfer after the program was closed. */
@Serializable
data class TransferJob(
    val id: String,
    val timestampMillis: Long,
    val kind: TransferKind,
    val rootLabel: String,
    val destinationLabel: String,
    val entries: List<TransferEntry>,
    /** What an [TransferKind.UNDO] takes back; its mappings are in the order of [entries]. */
    val undo: UndoBatch? = null,
) {
    /** Unlikely to exist already, and recognizable to whoever comes across one. */
    fun partName(entry: Int) = "$PART_PREFIX${id}_$entry"

    /** The folders involved, and files that were picked one by one. */
    val refs: List<String> get() = entries.flatMap { listOf(it.sourceFolderRef, it.folderRef, it.sourceRef) }.distinct()

    companion object {
        const val PART_PREFIX = "__nc_part_"

        suspend fun of(
            items: List<PreviewItem>,
            destination: Destination,
            keepOriginals: Boolean,
            states: FileChangeOperations?,
            rootLabel: String,
            id: String,
            nowMillis: Long,
        ) = TransferJob(
            id = id,
            timestampMillis = nowMillis,
            kind = if (keepOriginals) TransferKind.COPY else TransferKind.MOVE,
            rootLabel = rootLabel,
            destinationLabel = destination.label,
            entries = items
                .filter { it.isChanged && !it.hasBlockingIssue && !it.isExcluded && !it.item.isDirectory }
                .map {
                    TransferEntry(
                        sourceRef = it.item.platformRef,
                        sourceName = it.item.name,
                        sourceFolderRef = it.item.parentRef,
                        folderRef = destination.ref,
                        name = it.newName,
                        depth = it.item.depth,
                        size = it.item.sizeBytes,
                        change = it.change,
                        before = if (it.change == null) null else states?.read(it.item.platformRef),
                    )
                },
        )

        fun undoing(batch: UndoBatch, id: String, nowMillis: Long) = TransferJob(
            id = id,
            timestampMillis = nowMillis,
            kind = TransferKind.UNDO,
            rootLabel = batch.rootLabel,
            destinationLabel = batch.rootLabel,
            entries = batch.mappings.map {
                TransferEntry(
                    sourceRef = it.newRef,
                    sourceName = it.newName,
                    sourceFolderRef = it.movedTo ?: it.parentRef,
                    folderRef = it.parentRef,
                    name = it.oldName,
                    depth = it.depth,
                    change = it.before?.let { s -> StateChange(s.modifiedMillis, s.createdMillis, s.readOnly, s.hidden) },
                )
            },
            undo = batch,
        )
    }
}

enum class TransferState(val isSettled: Boolean = false) {
    /** About to be moved without copying. */
    DIRECT,
    /** Being written to a part file. */
    COPYING,
    /** The part file is complete, durable and equal to the original. */
    WHOLE,
    /** It has its final name; the original may still be there. */
    THERE,
    DONE(true),
    FAILED(true),
    /** The original was already gone. */
    GONE(true),
    /** The user stopped before its turn. */
    LEFT(true),
}

@Serializable
data class TransferStep(val entry: Int, val state: TransferState, val ref: String = "")

/** Write-ahead record of a transfer: the job on the first line, then a line per step. */
class TransferJournal(private val log: AppendLog) {
    suspend fun begin(job: TransferJob) = log.append(json.encodeToString(job), durable = true)

    /** Only [TransferState.WHOLE] has to outlive a power cut. The disk tells about everything else. */
    suspend fun mark(step: TransferStep) = log.append(json.encodeToString(step), durable = step.state == TransferState.WHOLE)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** Null when the journal ends before its first line does; nothing has happened then. */
        fun read(lines: List<String>): Pair<TransferJob, List<TransferStep?>>? {
            val job = lines.firstOrNull()?.let { runCatching { json.decodeFromString<TransferJob>(it) }.getOrNull() } ?: return null
            val steps = MutableList<TransferStep?>(job.entries.size) { null }
            for (line in lines.drop(1)) {
                // A line that was being written when the process died is of no use.
                val step = runCatching { json.decodeFromString<TransferStep>(line) }.getOrNull() ?: continue
                if (step.entry in steps.indices) steps[step.entry] = step
            }
            return job to steps
        }
    }
}

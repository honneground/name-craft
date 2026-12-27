package com.namecraft.engine

import com.namecraft.model.Destination
import com.namecraft.model.FileState
import com.namecraft.model.MadeFolder
import com.namecraft.model.PreviewItem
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
    /** The folder inside [folderRef] that it goes to: `2026/07`. */
    val subfolder: String = "",
    /** It is there already, and only its date or attributes change. */
    val stays: Boolean = false,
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
                .filter { it.isAffected && !it.hasBlockingIssue && !it.isExcluded && !it.item.isDirectory }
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
                        subfolder = it.folder,
                        stays = it.stays,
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
data class TransferStep(
    val entry: Int,
    val state: TransferState,
    val ref: String = "",
    /** The folder it is in, if that is not the one the job names. */
    val folderRef: String = "",
)

/** How far a copy was found equal to its original. Holds as long as neither of them has changed. */
@Serializable
data class TransferCheck(val same: Long, val source: FileStamp, val copy: FileStamp)

/** What the journal holds besides the steps. */
@Serializable
private data class TransferNote(
    val run: TransferRun? = null,
    /** The user wants it to rest until they say otherwise. */
    val paused: Boolean = false,
    val of: Int = -1,
    val written: Long = 0,
    val check: TransferCheck? = null,
    val made: MadeFolder? = null,
)

/** Who had an interrupted transfer go on. */
enum class TransferRun { USER, AUTOMATIC }

/** What a journal says about an interrupted transfer. */
class TransferRecord(
    val job: TransferJob,
    val steps: List<TransferStep?>,
    val checks: Map<Int, TransferCheck>,
    val isPaused: Boolean,
    /** How often it went on by itself since anything was last achieved. */
    val idleRuns: Int,
    val madeFolders: List<MadeFolder> = emptyList(),
) {
    val settled get() = steps.count { it?.state?.isSettled == true }

    /** Something that kills the program every time must not do so forever. */
    val mayGoOnByItself get() = !isPaused && idleRuns < MAX_IDLE_RUNS

    private companion object {
        const val MAX_IDLE_RUNS = 3
    }
}

/** Write-ahead record of a transfer: the job on the first line, then a line per step. */
class TransferJournal(private val log: AppendLog) {
    suspend fun begin(job: TransferJob) = log.append(json.encodeToString(job), durable = true)

    /** Only [TransferState.WHOLE] has to outlive a power cut. The disk tells about everything else. */
    suspend fun mark(step: TransferStep) = log.append(json.encodeToString(step), durable = step.state == TransferState.WHOLE)

    suspend fun goOn(run: TransferRun) = note(TransferNote(run = run))
    suspend fun pause() = note(TransferNote(paused = true), durable = true)
    suspend fun written(entry: Int, upTo: Long) = note(TransferNote(of = entry, written = upTo))
    suspend fun checked(entry: Int, check: TransferCheck) = note(TransferNote(of = entry, check = check))

    suspend fun made(folder: MadeFolder) = note(TransferNote(made = folder))

    private suspend fun note(note: TransferNote, durable: Boolean = false) = log.append(json.encodeToString(note), durable)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        // A line that was being written when the process died is of no use.
        private inline fun <reified T> decode(line: String) = runCatching { json.decodeFromString<T>(line) }.getOrNull()

        /** Null when the journal ends before its first line does; nothing has happened then. */
        fun read(lines: List<String>): TransferRecord? {
            val job = lines.firstOrNull()?.let { decode<TransferJob>(it) } ?: return null
            val steps = MutableList<TransferStep?>(job.entries.size) { null }
            val checks = HashMap<Int, TransferCheck>()
            val written = HashMap<Int, Long>()
            val made = mutableListOf<MadeFolder>()
            var isPaused = false
            var idleRuns = 0
            for (line in lines.drop(1)) {
                val step = decode<TransferStep>(line)
                if (step != null) {
                    if (step.entry !in steps.indices) continue
                    steps[step.entry] = step
                    if (step.state.isSettled || step.state == TransferState.WHOLE || step.state == TransferState.THERE) idleRuns = 0
                    continue
                }
                val note = decode<TransferNote>(line) ?: continue
                if (note.run != null) {
                    isPaused = false
                    idleRuns = if (note.run == TransferRun.USER) 0 else idleRuns + 1
                }
                if (note.paused) isPaused = true
                note.made?.let { made += it }
                // Writing the same part once more is no progress.
                if (note.written > (written[note.of] ?: 0)) {
                    written[note.of] = note.written
                    idleRuns = 0
                }
                if (note.check != null) {
                    if (note.check.same > (checks[note.of]?.same ?: 0)) idleRuns = 0
                    checks[note.of] = note.check
                }
            }
            return TransferRecord(job, steps, checks, isPaused, idleRuns, made)
        }
    }
}

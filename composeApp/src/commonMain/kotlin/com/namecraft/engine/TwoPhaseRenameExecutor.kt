package com.namecraft.engine

import com.namecraft.model.ExecutionResult
import com.namecraft.model.LogLevel
import com.namecraft.model.PreviewItem
import com.namecraft.model.RenameMapping
import com.namecraft.model.UndoBatch
import com.namecraft.model.joinName
import com.namecraft.model.splitName

interface RenameOperations {
    /**
     * Renames an entry within its folder and returns its new ref. Must fail, leaving both entries
     * untouched, when another entry already has [newName]. The executor's safety depends on it.
     */
    suspend fun rename(itemRef: String, newName: String): Result<String>
    suspend fun exists(itemRef: String): Boolean
    suspend fun resolveChildRef(parentRef: String, name: String): String?
    suspend fun parentRefOf(itemRef: String): String?
}

/**
 * Safe batch rename engine.
 *
 * Within a folder, an entry is renamed directly as soon as its target name is free, so a shifted
 * sequence (`1 -> 2 -> 3`) runs from its tail. What is left are true cycles (`a.jpg <-> b.jpg`) and
 * case-only renames (`Foo.jpg -> foo.jpg`): those go through a unique temporary name.
 *
 * Forward batches process deepest directories first so children rename cleanly before parents.
 * Undo batches process shallowest directories first so renamed parents are restored before children.
 *
 * Every step is journaled before it runs, and an entry that can reach neither its new nor its
 * original name is kept in the undo batch under the name it actually has.
 */
object TwoPhaseRenameExecutor {
    private const val MAX_SALVAGE_ATTEMPTS = 20

    private class Move(
        val entry: Int,
        val ref: String,
        val fromName: String,
        val toName: String,
        val isDirectory: Boolean,
    )

    private sealed interface Outcome {
        class Done(val ref: String) : Outcome

        /** [ref] and [name] are where the entry is now; same as before unless it was displaced. */
        class Failed(val reason: String, val ref: String, val name: String) : Outcome
    }

    suspend fun execute(
        items: List<PreviewItem>,
        ops: RenameOperations,
        rootLabel: String,
        token: String,
        nowMillis: Long,
        journal: RenameJournal = RenameJournal.None,
        /** Needed when items also get a new date or attributes. */
        states: FileChangeOperations? = null,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): ExecutionResult {
        val changed = items.filter { (it.isChanged || (states != null && it.change != null)) && !it.hasBlockingIssue && !it.isExcluded }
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

        val batch = UndoBatch(
            id = "undo_$token",
            timestampMillis = nowMillis,
            rootLabel = rootLabel,
            // Until an entry moves, its current location is its original one.
            mappings = changed.map {
                RenameMapping(
                    oldRef = it.item.platformRef,
                    newRef = it.item.platformRef,
                    oldName = it.item.name,
                    newName = it.item.name,
                    parentRef = it.item.parentRef,
                    depth = it.item.depth,
                    isDirectory = it.item.isDirectory,
                    before = if (it.change == null) null else states?.read(it.item.platformRef),
                )
            },
        )
        journal.begin(batch)

        val runner = Runner(ops, journal, tempPrefix = "__nc_tmp_$token")
        val logs = LogCollector(token, nowMillis)
        val mappings = mutableListOf<RenameMapping>()
        var succeeded = 0
        var failed = 0

        /** Right after the item itself, while its ref is still valid. Returns whether it worked. */
        suspend fun changeState(entry: Int, ref: String): Boolean {
            val preview = changed[entry]
            val change = preview.change
            if (change == null || states == null) return true
            val before = batch.mappings[entry].before
            val failure = if (before == null) "it cannot be read" else states.write(ref, change.applyTo(before)).exceptionOrNull()?.message
            if (failure == null) return true
            logs.add(LogLevel.ERROR, preview.item.name, preview.newName, "Date and attributes not changed: $failure")
            return false
        }

        // Deepest first so renaming a parent directory never breaks child refs.
        val groups = changed.indices
            .groupBy { changed[it].item.parentRef }
            .values
            .sortedByDescending { group -> group.maxOf { changed[it].item.depth } }

        for (group in groups) {
            for (i in group.filterNot { changed[it].isChanged }) {
                val item = changed[i].item
                if (changeState(i, item.platformRef)) {
                    succeeded++
                    mappings += batch.mappings[i]
                    logs.add(LogLevel.SUCCESS, item.name, item.name, "Date and attributes changed")
                } else {
                    failed++
                }
                onProgress(succeeded + failed, changed.size)
            }
            val moves = group.filter { changed[it].isChanged }.map { i ->
                val preview = changed[i]
                Move(i, preview.item.platformRef, preview.item.name, preview.newName, preview.item.isDirectory)
            }
            runner.run(moves) { move, outcome ->
                when (outcome) {
                    is Outcome.Done -> {
                        succeeded++
                        mappings += batch.mappings[move.entry].copy(newRef = outcome.ref, newName = move.toName)
                        logs.add(LogLevel.SUCCESS, move.fromName, move.toName, "Renamed successfully")
                        changeState(move.entry, outcome.ref)
                    }
                    is Outcome.Failed -> {
                        failed++
                        val displaced = outcome.name != move.fromName
                        if (displaced) {
                            mappings += batch.mappings[move.entry].copy(newRef = outcome.ref, newName = outcome.name)
                        }
                        val note = if (displaced) "now named '${outcome.name}', use Undo to restore" else "kept original name"
                        logs.add(LogLevel.ERROR, move.fromName, move.toName, "Rename failed: ${outcome.reason} ($note)")
                    }
                }
                onProgress(succeeded + failed, changed.size)
            }
        }

        return ExecutionResult(
            totalAttempted = changed.size,
            succeeded = succeeded,
            failed = failed,
            skipped = 0,
            undoBatch = if (mappings.isEmpty()) null else batch.copy(mappings = mappings),
            logs = logs.entries,
        )
    }

    /**
     * Restores original names. The returned [ExecutionResult.undoBatch] holds the entries that
     * still need restoring, so a failed undo can be retried.
     */
    suspend fun undo(
        batch: UndoBatch,
        ops: RenameOperations,
        token: String,
        nowMillis: Long,
        journal: RenameJournal = RenameJournal.None,
        states: FileChangeOperations? = null,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): ExecutionResult {
        journal.begin(batch)

        val runner = Runner(ops, journal, tempPrefix = "__nc_undo_$token")
        val logs = LogCollector(token, nowMillis)
        val total = batch.mappings.size
        val remaining = mutableListOf<RenameMapping>()
        val missing = mutableListOf<RenameMapping>()
        var succeeded = 0
        var failed = 0
        var directoryFailed = false

        // Original directory ref -> where that directory is now, so children can be found even
        // when their parent could not be restored.
        val directoryRefs = HashMap<String, String>()

        // Dates come last, because restoring a name inside a folder touches the date of the folder.
        val withState = mutableListOf<Pair<RenameMapping, String>>()

        // Shallowest first so parent folders are restored before their children.
        val groups = batch.mappings.indices
            .groupBy { batch.mappings[it].depth to batch.mappings[it].parentRef }
            .entries
            .sortedBy { it.key.first }
            .map { it.value }

        for (group in groups) {
            val moves = mutableListOf<Move>()
            for (i in group) {
                val mapping = batch.mappings[i]
                val currentRef = directoryRefs[mapping.parentRef]
                    ?.let { ops.resolveChildRef(it, mapping.newName) }
                    ?: mapping.newRef

                if (mapping.newName == mapping.oldName && mapping.before != null && ops.exists(currentRef)) {
                    withState += mapping to currentRef
                } else if (ops.exists(currentRef)) {
                    moves += Move(i, currentRef, mapping.newName, mapping.oldName, mapping.isDirectory)
                } else {
                    missing += mapping
                    logs.add(
                        LogLevel.WARNING,
                        mapping.newName,
                        mapping.oldName,
                        "Skipped: item was moved or deleted externally",
                    )
                    onProgress(succeeded + failed + missing.size, total)
                }
            }

            runner.run(moves) { move, outcome ->
                val mapping = batch.mappings[move.entry]
                when (outcome) {
                    is Outcome.Done -> {
                        if (mapping.before == null) succeeded++ else withState += mapping to outcome.ref
                        if (mapping.isDirectory) directoryRefs[mapping.oldRef] = outcome.ref
                        logs.add(LogLevel.SUCCESS, move.fromName, move.toName, "Restored original name")
                    }
                    is Outcome.Failed -> {
                        failed++
                        remaining += mapping.copy(newRef = outcome.ref, newName = outcome.name)
                        if (mapping.isDirectory) {
                            directoryFailed = true
                            directoryRefs[mapping.oldRef] = outcome.ref
                        }
                        logs.add(
                            LogLevel.ERROR,
                            move.fromName,
                            move.toName,
                            "Undo failed: ${outcome.reason} (still named '${outcome.name}')",
                        )
                    }
                }
                onProgress(succeeded + failed + missing.size, total)
            }
        }

        for ((mapping, ref) in withState.asReversed()) {
            val failure = states?.write(ref, mapping.before!!)?.exceptionOrNull()
            if (failure == null) {
                succeeded++
            } else {
                failed++
                remaining += mapping.copy(newRef = ref, newName = mapping.oldName)
                logs.add(LogLevel.ERROR, mapping.newName, mapping.oldName, "Date and attributes not restored: ${describe(failure)}")
            }
            onProgress(succeeded + failed + missing.size, total)
        }

        // Items below a folder that could not be restored look missing but are only unreachable.
        if (directoryFailed) remaining += missing

        return ExecutionResult(
            totalAttempted = total,
            succeeded = succeeded,
            failed = failed,
            skipped = missing.size,
            undoBatch = if (remaining.isEmpty()) null else batch.copy(mappings = remaining),
            logs = logs.entries,
        )
    }

    private fun describe(error: Throwable) = error.message ?: error::class.simpleName ?: "unknown error"

    /** Renames the entries of one folder at a time. */
    private class Runner(
        private val ops: RenameOperations,
        private val journal: RenameJournal,
        private val tempPrefix: String,
    ) {
        private var tempSeq = 0

        suspend fun run(moves: List<Move>, onOutcome: suspend (Move, Outcome) -> Unit) {
            // Names are compared case-insensitively because Windows and macOS do.
            val holders = HashMap<String, Int>()
            for (move in moves) holders[key(move.fromName)] = (holders[key(move.fromName)] ?: 0) + 1

            val ready = ArrayDeque<Move>()
            val waiting = LinkedHashMap<String, MutableList<Move>>()
            for (move in moves) {
                val target = key(move.toName)
                if (target in holders) waiting.getOrPut(target) { mutableListOf() } += move else ready += move
            }

            while (ready.isNotEmpty()) {
                val move = ready.removeFirst()
                val outcome = step(move.entry, move.ref, move.toName).fold(
                    onSuccess = { Outcome.Done(it) },
                    onFailure = { Outcome.Failed(describe(it), move.ref, move.fromName) },
                )
                onOutcome(move, outcome)

                // Also release waiters when this one failed: their rename then fails cleanly on the
                // occupied name instead of being staged for nothing.
                val source = key(move.fromName)
                val left = (holders[source] ?: 1) - 1
                if (left > 0) {
                    holders[source] = left
                } else {
                    holders.remove(source)
                    waiting.remove(source)?.let { ready.addAll(it) }
                }
            }

            runThroughTemporaryNames(waiting.values.flatten(), onOutcome)
        }

        private suspend fun runThroughTemporaryNames(moves: List<Move>, onOutcome: suspend (Move, Outcome) -> Unit) {
            class Staged(val move: Move, val tempName: String, val tempRef: String)

            val staged = ArrayList<Staged>(moves.size)
            for (move in moves) {
                val tempName = "${tempPrefix}_${tempSeq++}"
                step(move.entry, move.ref, tempName).fold(
                    onSuccess = { staged += Staged(move, tempName, it) },
                    onFailure = { onOutcome(move, Outcome.Failed(describe(it), move.ref, move.fromName)) },
                )
            }

            for (item in staged) {
                val result = step(item.move.entry, item.tempRef, item.move.toName)
                val outcome = result.fold(
                    onSuccess = { Outcome.Done(it) },
                    onFailure = { putBack(item.move, item.tempRef, item.tempName, describe(it)) },
                )
                onOutcome(item.move, outcome)
            }
        }

        /** Returns a staged entry to its original name, or to a recognizable one if that is taken. */
        private suspend fun putBack(move: Move, tempRef: String, tempName: String, reason: String): Outcome {
            step(move.entry, tempRef, move.fromName).onSuccess {
                return Outcome.Failed(reason, it, move.fromName)
            }
            val (stem, extension) = splitName(move.fromName, move.isDirectory)
            for (n in 1..MAX_SALVAGE_ATTEMPTS) {
                val name = joinName(if (n == 1) "$stem (restored)" else "$stem (restored $n)", extension)
                step(move.entry, tempRef, name).onSuccess {
                    return Outcome.Failed(reason, it, name)
                }
            }
            return Outcome.Failed(reason, tempRef, tempName)
        }

        private suspend fun step(entry: Int, ref: String, toName: String): Result<String> {
            journal.attempt(entry, toName)
            return ops.rename(ref, toName)
                .onSuccess { journal.moved(entry, toName, it) }
                .onFailure { journal.notMoved(entry) }
        }

        private fun key(name: String) = name.lowercase()
    }
}

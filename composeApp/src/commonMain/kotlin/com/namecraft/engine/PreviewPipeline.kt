package com.namecraft.engine

import com.namecraft.model.CopySuffixStyle
import com.namecraft.model.Destination
import com.namecraft.model.DiffSegment
import com.namecraft.model.DiffType
import com.namecraft.model.FileChanges
import com.namecraft.model.FileItem
import com.namecraft.model.PreviewItem
import com.namecraft.model.PreviewSummary
import com.namecraft.model.RenameRule
import com.namecraft.model.RenameTarget
import com.namecraft.model.splitName

data class PreviewOutput(
    val allItems: List<PreviewItem>,
    val summary: PreviewSummary,
)

object PreviewPipeline {
    fun compute(
        allItems: List<FileItem>,
        rules: List<RenameRule>,
        includeHidden: Boolean,
        target: RenameTarget,
        filterQuery: String,
        occupiedNames: Map<String, Set<String>> = emptyMap(),
        /** When set, names that are already taken get a number instead of blocking the batch. */
        copySuffix: CopySuffixStyle? = null,
        /** Ids of items that are shown but left alone. */
        excluded: Set<String> = emptySet(),
        /** Names typed by the user, by item id. They replace whatever the rules say. */
        manualNames: Map<String, String> = emptyMap(),
        /** When set, every item goes there and is part of the batch, even under its old name. */
        destination: Destination? = null,
        /** New dates and attributes, for every item of the batch. */
        changes: FileChanges = FileChanges(),
        /** Files with the same name but another extension share their new name and number. */
        keepsMatching: Boolean = false,
        checkCancelled: () -> Unit = {},
    ): PreviewOutput {
        val shown = FilterEngine.filter(
            items = allItems,
            includeHidden = includeHidden,
            target = target,
            query = filterQuery,
        )
        val matched = if (excluded.isEmpty()) shown else shown.filter { it.id !in excluded }
        val pipeline = RuleEngine.compile(rules)

        val leaders = if (keepsMatching) MatchingFiles.leaders(matched) else emptyMap()
        val perFolder = HashMap<String, Int>()
        var numberedCount = 0
        val led = HashMap<String, Triple<Int, Int, RuleApplicationResult>>()
        fun resultOf(item: FileItem, index: Int, folderIndex: Int) = manualNames[item.id]
            ?.let { RuleApplicationResult(it, emptyList(), splitName(it, item.isDirectory).first) }
            ?: pipeline.apply(item, index, folderIndex)
        // Numbers go by the order of the list, so the first of the files that belong together takes one for all.
        for (item in matched) {
            checkCancelled()
            val leader = leaders[item.id] ?: item
            if (leader.id in led) continue
            val folderIndex = perFolder[item.parentRef] ?: 0
            perFolder[item.parentRef] = folderIndex + 1
            led[leader.id] = Triple(numberedCount, folderIndex, resultOf(leader, numberedCount, folderIndex))
            numberedCount++
        }
        val results = matched.map { item ->
            checkCancelled()
            val leader = leaders[item.id] ?: item
            val (index, folderIndex, lead) = led.getValue(leader.id)
            if (leader.id == item.id) return@map lead
            val own = resultOf(item, index, folderIndex)
            if (item.id in manualNames) own else MatchingFiles.follow(item, own, leader, lead)
        }

        // Checked where the items will be, not where they are.
        val placed = if (destination == null) matched else matched.map { it.copy(parentRef = destination.ref) }
        val neighbors = if (destination == null) allItems else emptyList()
        val occupied = if (destination == null) occupiedNames else mapOf(destination.ref to destination.takenNames)

        val newNames = if (copySuffix == null) {
            results.map { it.newName }
        } else {
            FreeNames.resolve(placed, results.map { it.newName }, neighbors, occupied, copySuffix, staysInPlace = destination == null)
        }

        val planner = if (changes.isEmpty) null else ChangePlanner(changes)
        val candidates = placed.mapIndexed { i, item ->
            checkCancelled()
            val newName = newNames[i]
            val diff = DiffAlgorithm.diff(item.name, newName)
            var issues = results[i].issues
            val change = planner?.plan(item, newName) { issue -> if (issue !in issues) issues = issues + issue }
            PreviewItem(
                item = item,
                newName = newName,
                isChanged = destination != null || newName != item.name,
                oldDiff = diff.oldSegments,
                newDiff = diff.newSegments,
                issues = issues,
                isManual = item.id in manualNames,
                change = change,
            )
        }

        val validated = ConflictValidator.validate(candidates, neighbors, occupied)
            .let { checked -> if (destination == null) checked else checked.mapIndexed { i, entry -> entry.copy(item = matched[i]) } }
        var changedCount = 0
        var blockingCount = 0
        var warningCount = 0
        for (p in validated) {
            if (p.isAffected) changedCount++
            if (p.hasBlockingIssue) blockingCount++
            else if (p.hasWarning) warningCount++
        }

        val all = if (matched.size == shown.size) {
            validated
        } else {
            val batch = validated.iterator()
            shown.map { item ->
                if (item.id !in excluded) batch.next()
                else {
                    val name = listOf(DiffSegment(item.name, DiffType.UNCHANGED))
                    PreviewItem(item, item.name, isChanged = false, name, name, emptyList(), isExcluded = true)
                }
            }
        }
        return PreviewOutput(
            allItems = all,
            summary = PreviewSummary(
                totalMatched = shown.size,
                excludedCount = shown.size - matched.size,
                changedCount = changedCount,
                blockingCount = blockingCount,
                warningCount = warningCount,
                numberedCount = numberedCount,
            ),
        )
    }
}

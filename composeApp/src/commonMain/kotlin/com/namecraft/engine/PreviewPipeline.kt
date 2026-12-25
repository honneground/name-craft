package com.namecraft.engine

import com.namecraft.model.FileItem
import com.namecraft.model.PreviewItem
import com.namecraft.model.PreviewSummary
import com.namecraft.model.RenameRule
import com.namecraft.model.RenameTarget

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
        checkCancelled: () -> Unit = {},
    ): PreviewOutput {
        val matched = FilterEngine.filter(
            items = allItems,
            includeHidden = includeHidden,
            target = target,
            query = filterQuery,
        )
        val pipeline = RuleEngine.compile(rules)

        val candidates = ArrayList<PreviewItem>(matched.size)
        for (i in matched.indices) {
            checkCancelled()
            val item = matched[i]
            val result = pipeline.apply(item, i)
            val isChanged = result.newName != item.name
            val diff = if (isChanged) {
                DiffAlgorithm.diff(item.name, result.newName)
            } else {
                DiffAlgorithm.diff(item.name, item.name)
            }
            candidates += PreviewItem(
                item = item,
                newName = result.newName,
                isChanged = isChanged,
                oldDiff = diff.oldSegments,
                newDiff = diff.newSegments,
                issues = result.issues,
            )
        }

        val validated = ConflictValidator.validate(candidates, allItems, occupiedNames)
        var changedCount = 0
        var blockingCount = 0
        var warningCount = 0
        for (p in validated) {
            if (p.isChanged) changedCount++
            if (p.hasBlockingIssue) blockingCount++
            else if (p.hasWarning) warningCount++
        }

        return PreviewOutput(
            allItems = validated,
            summary = PreviewSummary(
                totalMatched = validated.size,
                changedCount = changedCount,
                blockingCount = blockingCount,
                warningCount = warningCount,
            ),
        )
    }
}

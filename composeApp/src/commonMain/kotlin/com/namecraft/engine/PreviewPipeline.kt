package com.namecraft.engine

import com.namecraft.model.CopySuffixStyle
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
        /** When set, names that are already taken get a number instead of blocking the batch. */
        copySuffix: CopySuffixStyle? = null,
        checkCancelled: () -> Unit = {},
    ): PreviewOutput {
        val matched = FilterEngine.filter(
            items = allItems,
            includeHidden = includeHidden,
            target = target,
            query = filterQuery,
        )
        val pipeline = RuleEngine.compile(rules)

        val results = matched.mapIndexed { i, item ->
            checkCancelled()
            pipeline.apply(item, i)
        }
        val newNames = if (copySuffix == null) {
            results.map { it.newName }
        } else {
            FreeNames.resolve(matched, results.map { it.newName }, allItems, occupiedNames, copySuffix)
        }

        val candidates = matched.mapIndexed { i, item ->
            checkCancelled()
            val newName = newNames[i]
            val diff = DiffAlgorithm.diff(item.name, newName)
            PreviewItem(
                item = item,
                newName = newName,
                isChanged = newName != item.name,
                oldDiff = diff.oldSegments,
                newDiff = diff.newSegments,
                issues = results[i].issues,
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

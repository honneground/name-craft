package com.namecraft.engine

import com.namecraft.model.FileItem
import com.namecraft.model.IssueCode
import com.namecraft.model.splitName

/** Files that belong together by their names: `a.jpg` with `a.raw`, and `a.jpg.json` with both. */
internal object MatchingFiles {
    /** By the id of each item, the one whose name it follows. Those on their own are not in it. */
    fun leaders(items: List<FileItem>): Map<String, FileItem> {
        val files = items.filter { !it.isDirectory }
        fun key(item: FileItem, name: String) = item.parentRef + "\n" + name.lowercase()
        val byStem = files.groupBy { key(it, splitName(it.name, false).first) }
        val byName = files.associateBy { key(it, it.name) }
        val leaders = HashMap<String, FileItem>()
        for (group in byStem.values) {
            // Its details fill the name, so the one that has some goes first.
            val leader = group.firstOrNull { it.exifDate != null } ?: group.firstOrNull { DetailsReader.canRead(it.name) } ?: group.first()
            for (item in group) if (item !== leader) leaders[item.id] = leader
        }
        // "a.jpg.json" describes "a.jpg", and goes where that goes.
        for (item in files) {
            val described = byName[key(item, splitName(item.name, false).first)] ?: continue
            if (described.id == item.id) continue
            val leader = leaders[described.id] ?: described
            if (leader.id != item.id) leaders[item.id] = leader
        }
        // Nobody follows one who follows.
        return leaders.filterValues { it.id !in leaders }
    }

    fun follow(item: FileItem, own: RuleApplicationResult, leader: FileItem, lead: RuleApplicationResult): RuleApplicationResult {
        val leaderStem = splitName(leader.name, false).first
        val stem = splitName(item.name, false).first
        // What is between the two names stays: the ".jpg" in "a.jpg.json".
        val between = stem.substring(minOf(leaderStem.length, stem.length))
        val extension = own.newName.removePrefix(own.stem)
        return RuleApplicationResult(
            newName = lead.stem + between + extension,
            issues = own.issues.filter { it.code != IssueCode.DETAIL_MISSING && it.code != IssueCode.EMPTY_NAME },
            stem = lead.stem + between,
        )
    }
}

package com.namecraft.engine

import com.namecraft.model.Destination
import com.namecraft.model.FileItem
import com.namecraft.model.FolderPlan
import com.namecraft.model.IssueCode
import com.namecraft.model.IssueSeverity
import com.namecraft.model.ValidationIssue

/** Decides into which folder inside the destination a file goes. */
internal object TargetFolders {
    /** `2026/07`, or nothing for the destination itself. */
    fun pathOf(item: FileItem, newName: String, destination: Destination, index: Int, onIssue: (ValidationIssue) -> Unit): String =
        when (destination.folders) {
            FolderPlan.NONE -> ""
            FolderPlan.KEEP -> item.relativeParentPath
            FolderPlan.TEMPLATE -> {
                // "{name}" is the name the file gets.
                val renamed = item.copy(name = newName)
                destination.template.split('/', '\\').mapNotNull { part ->
                    val name = RuleEngine.expandTemplate(part, renamed, index = index) { missing ->
                        onIssue(ValidationIssue(IssueSeverity.WARNING, IssueCode.DETAIL_MISSING, missing))
                    }
                    ConflictValidator.folderName(name).ifEmpty { null }
                }.joinToString("/")
            }
        }

    /** The names in the folders [paths] inside [destination], as in [Destination.takenBelow]. */
    suspend fun look(destination: Destination, paths: Collection<String>, ops: TransferOperations): Map<String, Set<String>?> {
        class Seen(val ref: String?, val names: Set<String>?)

        val seen = HashMap<String, Seen>()
        seen[""] = Seen(destination.ref, destination.takenNames)
        suspend fun at(path: String): Seen {
            seen[path.lowercase()]?.let { return it }
            val parent = at(path.substringBeforeLast('/', ""))
            val wanted = path.substringAfterLast('/')
            val name = nameIn(parent.names ?: emptySet(), wanted)
            val found = when {
                parent.names == null -> Seen(null, null)
                parent.ref == null || name == null -> Seen(null, emptySet())
                else -> ops.subfolder(parent.ref, name).let { ref -> Seen(ref, ref?.let { ops.namesIn(it) }) }
            }
            seen[path.lowercase()] = found
            return found
        }
        return paths.associate { it.lowercase() to at(it).names }
    }

    /** Two folders whose names only differ in upper and lower case are never wanted, and often not possible. */
    fun nameIn(names: Set<String>, wanted: String): String? =
        if (wanted in names) wanted else names.firstOrNull { it.equals(wanted, ignoreCase = true) }
}

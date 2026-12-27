package com.namecraft.model

import kotlinx.serialization.Serializable

/** What a file carries besides its name and contents. */
@Serializable
data class FileState(
    val modifiedMillis: Long,
    val createdMillis: Long,
    val readOnly: Boolean,
    val hidden: Boolean,
)

/** The parts of a [FileState] that change; null leaves one as it is. */
@Serializable
data class StateChange(
    val modifiedMillis: Long? = null,
    val createdMillis: Long? = null,
    val readOnly: Boolean? = null,
    val hidden: Boolean? = null,
) {
    fun applyTo(state: FileState) = FileState(
        modifiedMillis = modifiedMillis ?: state.modifiedMillis,
        createdMillis = createdMillis ?: state.createdMillis,
        readOnly = readOnly ?: state.readOnly,
        hidden = hidden ?: state.hidden,
    )
}

enum class TimeSource { KEEP, TAKEN, NAME, FIXED, SHIFT }

/** What to do to the date and attributes of every item in a batch. */
data class FileChanges(
    val time: TimeSource = TimeSource.KEEP,
    /** Local time, used with [TimeSource.FIXED]: `2026-07-04 10:15`. */
    val fixedTime: String = "",
    /** Used with [TimeSource.SHIFT]. */
    val shiftHours: Int = 0,
    val shiftMinutes: Int = 0,
    val alsoCreated: Boolean = false,
    val readOnly: Boolean? = null,
    val hidden: Boolean? = null,
) {
    val isEmpty: Boolean get() = time == TimeSource.KEEP && readOnly == null && hidden == null
}

enum class TransferMode { NONE, COPY, MOVE }

/** How the files are put into folders at their destination. */
enum class FolderPlan {
    /** Side by side. */
    NONE,
    /** Like the folders they come from. */
    KEEP,
    /** Folders made from a template such as `{exif_date:yyyy}/{artist}`. */
    TEMPLATE,
}

/** Another folder that receives the items, with the names that are already in it. */
data class Destination(
    val ref: String,
    val label: String,
    val takenNames: Set<String> = emptySet(),
    val folders: FolderPlan = FolderPlan.NONE,
    val template: String = "",
    /** The names in the folders inside it, by path in lower case. Null where a file is in the way of a folder. */
    val takenBelow: Map<String, Set<String>?> = emptyMap(),
    /** The opened folder for which this is the same folder. */
    val openedAs: String? = null,
    /** Files that are already in the right place just stay there. */
    val canStay: Boolean = false,
)

data class Transfer(
    val mode: TransferMode = TransferMode.NONE,
    val destination: Destination? = null,
    val folders: FolderPlan = FolderPlan.NONE,
    val template: String = DEFAULT_TEMPLATE,
) {
    companion object {
        const val DEFAULT_TEMPLATE = "{exif_date:yyyy}/{exif_date:MM}"
    }
}

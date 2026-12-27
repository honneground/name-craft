package com.namecraft.i18n

import com.namecraft.engine.TransferKind
import com.namecraft.state.BatchKind

/** Copy around the list of items and what happens to them. */
object BatchStrings {
    const val FILTER_EXAMPLES = "!draft, length>60, /IMG_\\d+/"

    private fun items(count: Int) = if (count == 1) "1 item" else "$count items"

    private fun verb(kind: BatchKind) = when (kind) {
        BatchKind.RENAME -> "Rename"
        BatchKind.COPY -> "Copy"
        BatchKind.MOVE -> "Move"
        BatchKind.CHANGE -> "Change"
    }

    private fun past(kind: BatchKind) = when (kind) {
        BatchKind.RENAME -> "Renamed"
        BatchKind.COPY -> "Copied"
        BatchKind.MOVE -> "Moved"
        BatchKind.CHANGE -> "Changed"
    }

    fun button(kind: BatchKind, count: Int) = if (count == 0) verb(kind) else "${verb(kind)} ${items(count)}"

    fun running(kind: BatchKind?, done: Int, total: Int) = when (kind) {
        null -> "Undoing… $done / $total"
        BatchKind.RENAME -> "Renaming… $done / $total"
        BatchKind.COPY -> "Copying… $done / $total"
        BatchKind.MOVE -> "Moving… $done / $total"
        BatchKind.CHANGE -> "Changing… $done / $total"
    }

    fun done(kind: BatchKind, succeeded: Int, failed: Int) =
        if (failed == 0) "${past(kind)} ${items(succeeded)}"
        else "${past(kind)} ${items(succeeded)}, $failed failed. See the activity log."

    fun transferred(kind: TransferKind, succeeded: Int, failed: Int, left: Int, stopped: Boolean): String {
        val done = when (kind) {
            TransferKind.COPY -> "Copied"
            TransferKind.MOVE -> "Moved"
            TransferKind.UNDO -> "Moved back"
        } + " " + items(succeeded)
        return listOfNotNull(
            done,
            "$failed failed".takeIf { failed > 0 },
            (if (stopped) "$left left where they were" else "$left skipped").takeIf { left > 0 },
        ).joinToString(", ") + if (failed > 0) ". See the activity log." else ""
    }

    const val PAUSE = "Pause"
    const val PAUSING = "Pausing…"
    const val CONTINUE = "Continue"
    const val STOP_HERE = "Stop here"
    fun unfinishedTitle(kind: TransferKind, destination: String) = when (kind) {
        TransferKind.COPY -> "Copying to \"$destination\" is not finished"
        TransferKind.MOVE -> "Moving to \"$destination\" is not finished"
        TransferKind.UNDO -> "Moving back to \"$destination\" is not finished"
    }
    fun unfinishedBody(done: Int, total: Int, reason: String?) =
        "$done of $total done." + (if (reason == null) "" else " $reason.") + " Continue where it stopped, or stop here and leave the rest where it is."
    fun unfinishedShort(done: Int, total: Int, reason: String?) = "$done of $total done." + if (reason == null) "" else " $reason."
    const val CONTINUING = "Continuing…"
    const val TRANSFERS = "Copying and moving"
    const val UNFINISHED_FIRST = "Finish or stop the interrupted transfer first."
    const val NO_JOURNAL = "Progress cannot be saved on this device, so nothing was started."
    const val SAMPLES_STAY = "Open a folder to use this. The samples are only names."
    const val NO_FOLDERS = "This browser cannot open folders"
    const val NO_FOLDERS_HINT = "Use Chrome or Edge on a computer, or install the app. To look around here, open the sample files under Settings > Advanced."
    const val ONLY_COPIES = "Files added one by one can only be copied. Open their folder to move them."

    fun confirmTitle(kind: BatchKind, count: Int) = "${verb(kind)} ${items(count)}?"

    fun confirmBody(kind: BatchKind, folder: String, destination: String?) = when (kind) {
        BatchKind.COPY -> "From \"$folder\" to \"$destination\". The originals stay as they are."
        BatchKind.MOVE -> "From \"$folder\" to \"$destination\". You can undo this afterwards."
        else -> "In \"$folder\". You can undo this afterwards."
    }

    fun leftOut(count: Int) = "$count left out"
    fun readingDetails(done: Int, total: Int) = "Reading photo and music details… $done / $total"

    const val INCLUDE_ALL = "Include all"
    const val INCLUDE_NONE = "Leave all out"
    const val INCLUDE = "Include"
    const val LIST_MENU = "More for this list"
    const val ROW_MENU = "More for this item"
    const val EDIT_NAME = "Edit the new name"
    const val EDIT_NAME_LABEL = "New name"
    const val USE_RULES = "Use the rules again"
    const val TO_TOP = "Move to the top"
    const val TO_BOTTOM = "Move to the bottom"
    const val DRAG = "Drag to move"
    const val ARRANGE = "Arrange by hand"
    const val SORT_AGAIN = "Sort automatically"
    const val NAME_LIST = "Paste a list of names"
    const val NAME_LIST_LABEL = "One new name per line, or the old and the new name in two columns"
    const val KEEP_EXTENSIONS = "Keep the extensions"
    const val COPY_NAMES = "Copy the current names"
    const val EDITED = "Edited by hand"
    fun dropManual(count: Int) = if (count == 1) "Discard 1 edited name" else "Discard $count edited names"
    fun listByOrder(lines: Int, items: Int) = when {
        lines == items -> "Fits: ${items(items)} in the order shown"
        lines < items -> "$lines names for ${items(items)}. The last ones keep the name from the rules."
        else -> "$lines names for ${items(items)}. The last ones are not used."
    }
    fun listByName(found: Int, lines: Int) = "Matched by the old name: $found of $lines"

    const val TRANSFER = "Copy or move"
    const val STAY = "Stay here"
    const val COPY = "Copy"
    const val MOVE = "Move"
    const val DESTINATION = "Into this folder"
    const val CHOOSE = "Choose"
    const val THIS_FOLDER = "This folder"
    const val FOLDERS = "Subfolders there"
    const val FOLDERS_NONE = "None"
    const val FOLDERS_KEEP = "Same as here"
    const val FOLDERS_NEW = "New"
    const val FOLDERS_NONE_HINT = "Files only. Those from subfolders end up side by side."
    const val FOLDERS_KEEP_HINT = "Turn on Subfolders above the list to include the files in them."
    const val TEMPLATE = "Folder names, with / between levels"
    val TEMPLATES = listOf(
        "Year / month" to "{exif_date:yyyy}/{exif_date:MM}",
        "Day" to "{exif_date:yyyy-MM-dd}",
        "First letter" to "{name:1}",
        "Name" to "{name}",
        "Type" to "{ext}",
        "Artist / album" to "{artist}/{album}",
        "Camera" to "{camera}",
    )

    const val CHANGES = "Date and attributes"
    const val TIME = "Modified date"
    const val TIME_KEEP = "Keep"
    const val TIME_TAKEN = "Date taken"
    const val TIME_NAME = "From the new name"
    const val TIME_FIXED = "Set"
    const val TIME_SHIFT = "Shift"
    const val FIXED_LABEL = "Date, with or without a time"
    const val HOURS = "Hours"
    const val MINUTES = "Minutes"
    const val ALSO_CREATED = "Created date too"
    const val READ_ONLY = "Read-only"
    const val HIDDEN = "Hidden"
    const val KEEP = "Keep"
    const val ON = "On"
    const val OFF = "Off"
    fun newDate(text: String) = "Modified: $text"
    fun newCreated(text: String) = "Created: $text"
}

package com.namecraft.i18n

/** Copy of the panel that shows what is in a file. */
object ViewerStrings {
    const val VIEW = "Look inside"
    const val PREVIOUS = "Previous item"
    const val NEXT = "Next item"
    const val LOADING = "Loading…"
    const val UNKNOWN = "This kind of file cannot be shown here"
    const val FOLDER = "Folder"
    const val EMPTY = "This file is empty"
    const val TOO_LARGE = "This picture is too large to show here"
    const val UNREADABLE = "This file cannot be read right now"
    const val SAMPLE = "The samples are only names, with nothing inside"
    const val CUT = "This is only the beginning of the file"
    const val NEW_NAME = "New name"
    const val SIZE = "Size"
    const val MODIFIED = "Modified"
    const val DIMENSIONS = "Dimensions"
    const val TAKEN = "Taken"
    const val TITLE = "Title"
    const val ARTIST = "Artist"
    const val ALBUM = "Album"
    const val AUTHOR = "Author"
    const val CAMERA = "Camera"
    const val SHOT = "Exposure"
    const val LOCATION = "In"
    fun picture(name: String) = "Picture: $name"
}

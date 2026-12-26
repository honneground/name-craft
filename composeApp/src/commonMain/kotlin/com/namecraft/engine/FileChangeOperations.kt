package com.namecraft.engine

import com.namecraft.model.FileState

/** Dates and attributes, for systems that let programs change them. */
interface FileChangeOperations {
    /** Windows alone has a hidden attribute and lets programs set the created date. */
    val canChangeWindowsAttributes: Boolean

    suspend fun read(itemRef: String): FileState?
    suspend fun write(itemRef: String, state: FileState): Result<Unit>
}

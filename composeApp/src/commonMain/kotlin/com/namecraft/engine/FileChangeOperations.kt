package com.namecraft.engine

import com.namecraft.model.Destination
import com.namecraft.model.FileState

/** Operations beyond renaming, for systems that allow them. */
interface FileChangeOperations {
    /** Windows alone has a hidden attribute and lets programs set the created date. */
    val canChangeWindowsAttributes: Boolean

    suspend fun pickDestination(): Destination?

    /** The names in the folder [ref]; null when it cannot be read. */
    suspend fun namesIn(ref: String): Set<String>?

    /**
     * Both must fail, leaving everything as it was, when [newName] is taken in [folderRef]. They
     * return the new ref.
     */
    suspend fun copy(itemRef: String, folderRef: String, newName: String): Result<String>
    suspend fun move(itemRef: String, folderRef: String, newName: String): Result<String>

    suspend fun read(itemRef: String): FileState?
    suspend fun write(itemRef: String, state: FileState): Result<Unit>
}

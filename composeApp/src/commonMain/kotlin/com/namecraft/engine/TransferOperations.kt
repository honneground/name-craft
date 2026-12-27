package com.namecraft.engine

import com.namecraft.model.Destination
import kotlinx.serialization.Serializable

/** What tells whether a file is still the same. The size is unknown for some files in the cloud. */
@Serializable
data class FileStamp(val size: Long?, val modifiedMillis: Long)

/** Thrown by [TransferOperations.openWriter] where a file can only be written from its start. */
class NotResumableException : Exception("This folder does not let files be continued")

/**
 * The single steps a transfer is made of. Each one either happens or leaves everything as it was,
 * so [TransferRunner] can be stopped between any two of them and find its way again later.
 *
 * Unless stated otherwise the functions throw when they fail.
 */
interface TransferOperations {
    suspend fun pickDestination(): Destination?

    /** The names in the folder [ref]; null when it cannot be read, for example without its drive. */
    suspend fun namesIn(ref: String): Set<String>?

    /** How [pickDestination] would name the opened folder [rootRef]. */
    suspend fun folderRef(rootRef: String): String = rootRef

    /** The folder [name] in another one; null when there is none, or something else with that name. */
    suspend fun subfolder(folderRef: String, name: String): String?

    /** Makes a folder and returns its ref. Fails when the name is taken. */
    suspend fun createFolder(folderRef: String, name: String): String

    /** Leaves a folder with anything in it alone. */
    suspend fun removeEmptyFolder(ref: String, parentRef: String)

    /** Has the system remember that these files and folders may be used, also after a restart. */
    suspend fun keepAccess(refs: List<String>) = Unit

    /** Whether [regainAccess] would work without asking the user. */
    suspend fun hasAccess(refs: List<String>): Boolean = true

    /** Gets that access back after a restart, which may ask the user. */
    suspend fun regainAccess(refs: List<String>) = Unit

    suspend fun releaseAccess(refs: List<String>) = Unit

    /** Null when there is no such file; throws when that cannot be told. */
    suspend fun stat(itemRef: String): FileStamp?

    /** The entry [name] in the folder; null when there is none. */
    suspend fun child(folderRef: String, name: String): String?

    /**
     * Moves without copying and returns the new ref; null where the system cannot, for example to
     * another drive. Never replaces a file.
     */
    suspend fun moveDirectly(itemRef: String, itemFolderRef: String, folderRef: String, newName: String): String?

    /** Creates an empty file. */
    suspend fun createPart(folderRef: String, name: String): String

    /** Continues [partRef] at [offset], dropping whatever it holds beyond that. */
    suspend fun openWriter(itemRef: String, partRef: String, offset: Long): PartWriter

    /** How many more bytes to write before they are made durable. */
    fun checkpointAfter(offset: Long): Long = 32L * 1024 * 1024

    /** Gives a complete part the dates and attributes of its original, as far as the system can. */
    suspend fun seal(itemRef: String, partRef: String) = Unit

    /** Compares two files from [offset] on. */
    suspend fun openComparison(firstRef: String, secondRef: String, offset: Long = 0): Comparison

    /** Gives a file of our own its final name. Never replaces a file. */
    suspend fun publish(partRef: String, folderRef: String, newName: String): String

    suspend fun delete(itemRef: String, folderRef: String)
}

interface PartWriter {
    /** Copies up to [length] bytes from where it is; returns how many, 0 at the end of the original. */
    suspend fun copy(length: Int): Int

    /** Makes everything written so far survive a crash and a power cut. */
    suspend fun commit()

    suspend fun close()
}

interface Comparison {
    /** Compares the next [length] bytes: how many were equal, 0 when both end here, -1 when they differ. */
    suspend fun next(length: Int): Int

    suspend fun close()
}

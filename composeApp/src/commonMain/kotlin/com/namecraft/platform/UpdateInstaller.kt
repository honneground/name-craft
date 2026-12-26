package com.namecraft.platform

/** How far the installation of a new version has come. */
sealed interface InstallStep {
    data object NotStarted : InstallStep

    /** [total] is 0 until it is known. */
    data class Downloading(val done: Long, val total: Long) : InstallStep
    data object Verifying : InstallStep

    /** Android wants the user to allow this app to install others, once. */
    data object NeedsPermission : InstallStep

    /** The system asks the user, and does the rest. */
    data object Confirming : InstallStep

    /** Everything is prepared. The app has to close now, and comes back as the new version. */
    data object Restarting : InstallStep

    /** Only the administrator may install it, with [command]. */
    data class ByHand(val command: String) : InstallStep
    data class Failed(val reason: InstallFailure) : InstallStep
}

enum class InstallFailure { DOWNLOAD, UNTRUSTED, REPLACE }

class InstallException(val reason: InstallFailure, cause: Throwable? = null) : Exception(reason.name, cause)

/** Fetches a new version and puts it in the place of this one. */
interface UpdateInstaller {
    /** False where this copy cannot replace itself, so that only the download page is left. */
    val canInstall: Boolean

    /**
     * Leaves the package for [version] on this device, whole and with the signature of this
     * project, or throws an [InstallException]. Goes on where an interrupted download ended.
     */
    suspend fun download(version: String, onStep: (InstallStep) -> Unit)

    /** Installs what [download] has left, as far as that goes without the user. */
    suspend fun install(version: String): InstallStep

    /** Whether the package is there already. */
    fun hasDownload(version: String): Boolean

    /** Leads to the place where the user can give the permission. */
    fun askForPermission() = Unit

    /** Removes what earlier updates have left. */
    fun cleanUp()
}

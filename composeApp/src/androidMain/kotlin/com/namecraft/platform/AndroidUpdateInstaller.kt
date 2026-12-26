package com.namecraft.platform

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import com.namecraft.engine.UpdateSource
import java.io.File

/** Hands the package to Android, which asks the user and only takes one with the signature of this app. */
class AndroidUpdateInstaller(private val app: Context, source: UpdateSource) : UpdateInstaller {
    private val download = UpdateDownload(File(app.cacheDir, "updates"), source)

    override val canInstall get() = true

    private fun name(version: String) = "NameCraft-$version-android.apk"

    override fun hasDownload(version: String) = download.file(name(version)).isFile

    override suspend fun download(version: String, onStep: (InstallStep) -> Unit) {
        download.fetch(version, name(version), onStep)
    }

    override suspend fun install(version: String): InstallStep {
        // Before Android 8 there is one switch for the whole device, which Android asks for by itself.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !app.packageManager.canRequestPackageInstalls()) {
            return InstallStep.NeedsPermission
        }
        val address = FileProvider.getUriForFile(app, "${app.packageName}.updates", download.file(name(version)))
        open(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(address, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
        return InstallStep.Confirming
    }

    override fun askForPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        try {
            open(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}")))
        } catch (e: InstallException) {
            Log.w("NameCraft", "No settings for installing apps", e)
        }
    }

    private fun open(intent: Intent) = try {
        app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        throw InstallException(InstallFailure.REPLACE, e)
    }

    override fun cleanUp() = download.clear()

    companion object {
        /** A build for tests can be pointed to another place from outside. A released one cannot. */
        fun source(app: Context): UpdateSource {
            val file = File(app.filesDir, "update-source.json")
            val isForTests = app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
            return if (isForTests && file.isFile) UpdateSource.read(file.readText()) else UpdateSource()
        }
    }
}

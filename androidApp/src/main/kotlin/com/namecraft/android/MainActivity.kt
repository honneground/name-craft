package com.namecraft.android

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import com.namecraft.App
import com.namecraft.platform.AndroidFileSystemBridge
import com.namecraft.platform.AndroidPickers
import com.namecraft.platform.AndroidPlatformContext
import com.namecraft.platform.AndroidStorage
import com.namecraft.state.NameCraftController
import com.namecraft.ui.theme.isDarkTheme
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel

/**
 * What must outlive the activity. Android recreates that one for a new window size, font size or
 * language, also while the folder picker is in front of it.
 */
class NameCraftSession(application: Application) : AndroidViewModel(application) {
    private val scope = MainScope()
    val fileSystem = AndroidFileSystemBridge(application)
    val controller: NameCraftController

    init {
        AndroidPlatformContext.init(application)
        controller = NameCraftController(scope, fileSystem, AndroidStorage(application))
    }

    override fun onCleared() = scope.cancel()
}

/** Up to Android 9 the picker hides the internal storage, and with it most folders, unless asked to show it. */
private class OpenFolder : ActivityResultContracts.OpenDocumentTree() {
    override fun createIntent(context: Context, input: Uri?): Intent = super.createIntent(context, input)
        .putExtra("android.provider.extra.SHOW_ADVANCED", true)
        .putExtra("android.content.extra.SHOW_ADVANCED", true)
}

class MainActivity : ComponentActivity() {
    private val session: NameCraftSession by viewModels()
    private val fileSystemBridge get() = session.fileSystem
    private val controller get() = session.controller

    private val pickers = object : AndroidPickers {
        override fun openTree() = openDocumentTreeLauncher.launch(null)
        override fun openFiles() = openMultipleDocumentsLauncher.launch(arrayOf("*/*"))
        override fun requestLegacyStoragePermission() = askForLegacyStorage()
    }

    private val openDocumentTreeLauncher = registerForActivityResult(OpenFolder()) { uri: Uri? ->
        if (uri != null) {
            try {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                contentResolver.takePersistableUriPermission(uri, flags)
            } catch (_: SecurityException) {
                // Some providers grant temporary access without persistable permission.
            }
        }
        fileSystemBridge.deliverPickedTree(uri)
    }

    private val openMultipleDocumentsLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        fileSystemBridge.deliverPickedDocuments(uris)
    }

    private val legacyStoragePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val allGranted = grants.values.all { it }
        fileSystemBridge.deliverPermissionResult(allGranted)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        fileSystemBridge.pickers = pickers

        setContent {
            val hasDynamicColors = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            val dynamicLight = if (hasDynamicColors) dynamicLightColorScheme(this) else null
            val dynamicDark = if (hasDynamicColors) dynamicDarkColorScheme(this) else null

            // The system picks icon colors by its own theme; the app may be set to the other one.
            val state by controller.state.collectAsState()
            val dark = isDarkTheme(state.settings)
            LaunchedEffect(dark) {
                val bars = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                else SystemBarStyle.light(Color.TRANSPARENT, Color.argb(0x80, 0x1B, 0x1B, 0x1B))
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
            }
            BackHandler(enabled = state.sidePanel != null) { controller.openPanel(null) }
            App(
                controller = controller,
                dynamicLightColorScheme = dynamicLight,
                dynamicDarkColorScheme = dynamicDark,
            )
        }
    }

    private fun askForLegacyStorage() {
        val permissions = arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
        val granted = Build.VERSION.SDK_INT > Build.VERSION_CODES.Q || permissions.all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
        if (granted) fileSystemBridge.deliverPermissionResult(true) else legacyStoragePermissionLauncher.launch(permissions)
    }

    override fun onDestroy() {
        // A new activity may already have taken over.
        if (fileSystemBridge.pickers === pickers) fileSystemBridge.pickers = null
        super.onDestroy()
    }
}

package com.namecraft.android

import android.Manifest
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
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import com.namecraft.App
import com.namecraft.platform.AndroidPickers
import com.namecraft.ui.theme.isDarkTheme

/** Up to Android 9 the picker hides the internal storage, and with it most folders, unless asked to show it. */
private class OpenFolder : ActivityResultContracts.OpenDocumentTree() {
    override fun createIntent(context: Context, input: Uri?): Intent = super.createIntent(context, input)
        .putExtra("android.provider.extra.SHOW_ADVANCED", true)
        .putExtra("android.content.extra.SHOW_ADVANCED", true)
}

class MainActivity : ComponentActivity() {
    private val session by lazy { NameCraftSession.of(this) }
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

    /** The transfer runs either way; without the permission it just does not show. */
    private val notificationPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    private fun askForNotifications() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || session.hasAskedForNotifications) return
        session.hasAskedForNotifications = true
        val permission = Manifest.permission.POST_NOTIFICATIONS
        if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
            notificationPermissionLauncher.launch(permission)
        }
    }

    override fun onStart() {
        super.onStart()
        session.onShown()
    }

    override fun onStop() {
        session.onHidden()
        super.onStop()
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
            val isTransferring = state.isExecuting && state.canPause
            LaunchedEffect(isTransferring) { if (isTransferring) askForNotifications() }
            BackHandler(enabled = state.sidePanel != null || state.viewedId != null) {
                if (state.sidePanel != null) controller.openPanel(null) else controller.view(null)
            }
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

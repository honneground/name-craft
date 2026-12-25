package com.namecraft.android

import android.Manifest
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
import com.namecraft.platform.AndroidFileSystemBridge
import com.namecraft.platform.AndroidPlatformContext
import com.namecraft.platform.AndroidStorage
import com.namecraft.state.NameCraftController
import com.namecraft.ui.theme.isDarkTheme
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel

class MainActivity : ComponentActivity() {
    private val appScope = MainScope()
    private lateinit var fileSystemBridge: AndroidFileSystemBridge
    private lateinit var controller: NameCraftController

    private val openDocumentTreeLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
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

        AndroidPlatformContext.init(applicationContext)
        fileSystemBridge = AndroidFileSystemBridge(
            context = applicationContext,
            launchOpenTree = { openDocumentTreeLauncher.launch(null) },
            launchOpenFiles = { openMultipleDocumentsLauncher.launch(arrayOf("*/*")) },
            requestLegacyStoragePermission = {
                if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) {
                    val perms = arrayOf(
                        Manifest.permission.READ_EXTERNAL_STORAGE,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    )
                    val alreadyGranted = perms.all {
                        ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
                    }
                    if (alreadyGranted) {
                        fileSystemBridge.deliverPermissionResult(true)
                    } else {
                        legacyStoragePermissionLauncher.launch(perms)
                    }
                } else {
                    fileSystemBridge.deliverPermissionResult(true)
                }
            },
        )

        val storage = AndroidStorage(applicationContext)
        controller = NameCraftController(
            scope = appScope,
            fileSystem = fileSystemBridge,
            storage = storage,
        )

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
            BackHandler(enabled = state.isSettingsOpen) { controller.setSettingsOpen(false) }
            App(
                controller = controller,
                dynamicLightColorScheme = dynamicLight,
                dynamicDarkColorScheme = dynamicDark,
            )
        }
    }

    override fun onDestroy() {
        appScope.cancel()
        super.onDestroy()
    }
}

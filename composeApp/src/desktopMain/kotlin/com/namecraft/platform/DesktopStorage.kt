package com.namecraft.platform

import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.util.Locale

class DesktopStorage : PlatformStorage {
    private val configDir: File by lazy {
        val os = (System.getProperty("os.name") ?: "").lowercase()
        val home = System.getProperty("user.home") ?: "."
        val dir = when {
            os.contains("win") -> {
                val appData = System.getenv("APPDATA")
                if (!appData.isNullOrBlank()) File(appData, "NameCraft")
                else File(home, "AppData/Roaming/NameCraft")
            }
            os.contains("mac") -> File(home, "Library/Application Support/NameCraft")
            else -> {
                val xdg = System.getenv("XDG_CONFIG_HOME")
                if (!xdg.isNullOrBlank()) File(xdg, "name-craft")
                else File(home, ".config/name-craft")
            }
        }
        dir.apply { mkdirs() }
    }

    override fun readText(key: String): String? {
        return try {
            val f = File(configDir, "$key.json")
            if (f.isFile) f.readText(Charsets.UTF_8) else null
        } catch (_: Throwable) {
            null
        }
    }

    override fun writeText(key: String, value: String) {
        try {
            configDir.mkdirs()
            val target = File(configDir, "$key.json")
            val tmp = File(configDir, "$key.json.tmp")
            tmp.writeText(value, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.writeText(value, Charsets.UTF_8)
                tmp.delete()
            }
        } catch (_: Throwable) {
            // Non-fatal persistence failure.
        }
    }

    override fun copyToClipboard(text: String) {
        try {
            val clipboard = Toolkit.getDefaultToolkit().systemClipboard
            clipboard.setContents(StringSelection(text), null)
        } catch (_: Throwable) {
            // Headless or restricted clipboard environment.
        }
    }
}

actual fun createPlatformFileSystem(): PlatformFileSystem = DesktopFileSystem()
actual fun createPlatformStorage(): PlatformStorage = DesktopStorage()
actual fun currentTimeMillis(): Long = System.currentTimeMillis()
actual fun isSystemLanguageChinese(): Boolean {
    val lang = Locale.getDefault().language.lowercase()
    return lang == "zh"
}

package com.namecraft.platform

import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.TimeZone

class DesktopStorage(configDirOverride: File? = null) : PlatformStorage {
    private val configDir: File by lazy {
        configDirOverride?.apply { mkdirs() } ?: defaultConfigDir()
    }

    private fun defaultConfigDir(): File {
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
        return dir.apply { mkdirs() }
    }

    override fun readText(key: String): String? {
        return try {
            val f = File(configDir, "$key.json")
            if (f.isFile) f.readText(Charsets.UTF_8) else null
        } catch (_: Throwable) {
            null
        }
    }

    @Synchronized
    override fun writeText(key: String, value: String): Boolean {
        return try {
            configDir.mkdirs()
            val target = File(configDir, "$key.json").toPath()
            val tmp = File(configDir, "$key.json.tmp").toPath()
            Files.writeString(tmp, value)
            try {
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING)
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    override suspend fun openLog(key: String, keep: Boolean): AppendLog? {
        val lock = try {
            lockLog(key)
        } catch (_: IOException) {
            return null
        } ?: throw LogBusyException()
        return try {
            FileAppendLog(logFile(key), keep, lock)
        } catch (_: IOException) {
            lock.close()
            null
        }
    }

    override suspend fun readLeftoverLog(key: String): List<String>? = ifUnused(key) { file ->
        if (file.isFile) file.readLines(Charsets.UTF_8) else null
    }

    override suspend fun deleteLeftoverLog(key: String) {
        ifUnused(key) { it.delete() }
    }

    private fun logFile(key: String) = File(configDir, "$key.log")

    private fun <T> ifUnused(key: String, block: (File) -> T): T? = try {
        lockLog(key)?.use { block(logFile(key)) }
    } catch (_: IOException) {
        null
    }

    /** The operating system drops this lock when the process dies, so it cannot get stuck. */
    private fun lockLog(key: String): Closeable? {
        val channel = FileChannel.open(
            File(configDir, "$key.lock").toPath(),
            StandardOpenOption.CREATE,
            StandardOpenOption.WRITE,
        )
        val lock = try {
            channel.tryLock()
        } catch (_: OverlappingFileLockException) {
            null
        }
        if (lock == null) {
            channel.close()
            return null
        }
        return channel
    }

    private class FileAppendLog(private val file: File, keep: Boolean, private val lock: Closeable) : AppendLog {
        private val out = FileOutputStream(file, keep)

        init {
            // The last line may have been cut off.
            if (keep) out.write('\n'.code)
        }

        override suspend fun append(line: String, durable: Boolean) {
            out.write((line + "\n").toByteArray(Charsets.UTF_8))
            if (durable) out.fd.sync()
        }

        override suspend fun close() {
            out.close()
            lock.close()
        }

        override suspend fun discard() {
            out.close()
            file.delete()
            lock.close()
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
actual fun utcOffsetMillis(epochMillis: Long): Long = TimeZone.getDefault().getOffset(epochMillis).toLong()

package com.namecraft.platform

import java.io.File
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_INT
import java.nio.charset.StandardCharsets.UTF_16LE
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardOpenOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun desktopFolderMenu(): FolderMenu? {
    val launcher = System.getProperty("jpackage.app-path")?.let(::File)?.takeIf { it.isFile } ?: return null
    val os = System.getProperty("os.name")
    return when {
        os.startsWith("Windows") -> WindowsFolderMenu(launcher.path)
        os.startsWith("Linux") -> {
            val image = System.getenv("APPIMAGE")?.let(::File)?.takeIf { it.isFile } ?: launcher
            val data = System.getenv("XDG_DATA_HOME")?.let(::File)?.takeIf { it.isAbsolute }
                ?: File(System.getProperty("user.home"), ".local/share")
            LinuxFolderMenu(image.path, File(data, "applications"))
        }
        else -> null
    }
}

/** Explorer calls the app directly. The final dot also keeps the quote intact at a drive root. */
internal class WindowsFolderMenu(
    private val program: String,
    root: String = "Software\\Classes\\Directory",
) : FolderMenu {
    private val commands = mapOf(
        "$root\\shell\\NameCraft" to "\"$program\" \"%1\\.\"",
        "$root\\Background\\shell\\NameCraft" to "\"$program\" \"%V\\.\"",
    )

    override suspend fun enabled() = withContext(Dispatchers.IO) {
        Arena.ofConfined().use { arena ->
            val registry = UserRegistry(arena)
            commands.all { (key, command) -> registry.read("$key\\command") == command }
        }
    }

    override suspend fun setEnabled(enabled: Boolean) = withContext(Dispatchers.IO) {
        Arena.ofConfined().use { arena ->
            val registry = UserRegistry(arena)
            for ((key, command) in commands) {
                if (enabled) {
                    registry.set("$key\\command", null, command)
                    registry.set(key, "Icon", "\"$program\",0")
                    registry.set(key, null, "Open with Name Craft")
                } else {
                    registry.remove(key)
                }
            }
        }
    }
}

/** Only the current user's registry. Wide strings preserve non-ASCII install paths. */
internal class UserRegistry(private val arena: Arena) {
    private val library = SymbolLookup.libraryLookup("Advapi32", arena)
    private val user = MemorySegment.ofAddress(-2147483647L) // HKEY_CURRENT_USER
    private fun wide(value: String) = arena.allocateFrom(value, UTF_16LE)
    private fun call(name: String, vararg args: Any): Int {
        val descriptor = FunctionDescriptor.of(JAVA_INT, *args.map { if (it is Int) JAVA_INT else ADDRESS }.toTypedArray())
        val handle = Linker.nativeLinker().downcallHandle(library.find(name).orElseThrow(), descriptor)
        return handle.invokeWithArguments(*args) as Int
    }

    fun read(key: String): String? {
        val data = arena.allocate(131072, 2)
        val size = arena.allocateFrom(JAVA_INT, data.byteSize().toInt())
        val status = call("RegGetValueW", user, wide(key), MemorySegment.NULL, 2, MemorySegment.NULL, data, size)
        if (status == 2 || status == 3) return null
        check(status == 0) { "Cannot read the folder menu ($status)" }
        return data.getString(0, UTF_16LE)
    }

    fun set(key: String, name: String?, text: String) {
        val data = wide(text)
        val status = call("RegSetKeyValueW", user, wide(key), name?.let(::wide) ?: MemorySegment.NULL, 1, data, data.byteSize().toInt())
        check(status == 0) { "Cannot add the folder menu ($status)" }
    }

    fun remove(key: String) {
        val status = call("RegDeleteTreeW", user, wide(key))
        check(status == 0 || status == 2 || status == 3) { "Cannot remove the folder menu ($status)" }
    }
}

/** An Open With entry, never a change of the user's default file manager. */
internal class LinuxFolderMenu(program: String, private val directory: File) : FolderMenu {
    private val file = File(directory, "com.namecraft.app.folders.desktop").toPath()
    private val marker = "[Desktop Entry]\nX-NameCraft-Folders=true\n"
    private val entry = buildString {
        append(marker)
        append("Type=Application\nName=Name Craft\nNoDisplay=true\nMimeType=inode/directory;\n")
        append("Exec=\"")
        for (c in program) when (c) {
            '%' -> append("%%")
            '\\' -> append("\\\\\\\\")
            '"', '$', '`' -> append("\\\\").append(c)
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            else -> append(c)
        }
        append("\" %f\n")
    }

    private fun current(): String? {
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) return null
        check(Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
        return Files.readString(file).also { check(it.startsWith(marker)) }
    }

    override suspend fun enabled() = withContext(Dispatchers.IO) { current() == entry }

    override suspend fun setEnabled(enabled: Boolean) = withContext(Dispatchers.IO) {
        val existing = current()
        if (enabled) {
            Files.createDirectories(directory.toPath())
            if (existing == null) Files.writeString(file, entry, StandardOpenOption.CREATE_NEW)
            else Files.writeString(file, entry, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING, LinkOption.NOFOLLOW_LINKS)
        } else if (existing != null) Files.delete(file)
        val refresh = File("/usr/bin/update-desktop-database")
        if (refresh.canExecute()) {
            ProcessBuilder(refresh.path, directory.absolutePath).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD).start().waitFor()
        }
        Unit
    }
}

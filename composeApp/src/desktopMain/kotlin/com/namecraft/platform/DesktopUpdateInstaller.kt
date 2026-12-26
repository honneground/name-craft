package com.namecraft.platform

import java.io.File
import java.io.IOException
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The ways in which this program can be on a computer. Each has its own file in a release. */
enum class InstallKind(val file: String) {
    WINDOWS_INSTALLED("windows-x64.msi"),
    WINDOWS_PORTABLE("windows-x64-portable.zip"),
    MAC("macos-arm64.dmg"),
    APP_IMAGE("linux-x64.AppImage"),
    DEB("linux-x64.deb"),
}

/** [place] is what an update replaces: a folder, an app or a file. [program] is what starts it. */
class Installation(val kind: InstallKind, val place: File, val program: File) {
    companion object {
        /** Null when it runs from the source code, or from a place that it cannot write to. */
        fun find(): Installation? {
            val program = System.getProperty("jpackage.app-path")?.let(::File)?.takeIf { it.isFile } ?: return null
            val system = System.getProperty("os.name").lowercase()
            val isArm = System.getProperty("os.arch") == "aarch64"
            return when {
                "win" in system && "darwin" !in system -> {
                    val folder = program.parentFile
                    val programs = listOfNotNull(System.getenv("ProgramFiles"), System.getenv("ProgramW6432")).map(::File)
                    when {
                        programs.any { folder.startsWith(it) } -> Installation(InstallKind.WINDOWS_INSTALLED, folder, program)
                        canWriteTo(folder) -> Installation(InstallKind.WINDOWS_PORTABLE, folder, program)
                        else -> null
                    }
                }
                "mac" in system -> generateSequence(program) { it.parentFile }.firstOrNull { it.extension == "app" }
                    // Started right from a download, macOS runs a copy in a place nobody can write to.
                    ?.takeIf { isArm && canWriteTo(it.parentFile) }
                    ?.let { Installation(InstallKind.MAC, it, program) }
                isArm -> null
                else -> {
                    val image = System.getenv("APPIMAGE")?.let(::File)?.takeIf { it.isFile }
                    when {
                        image != null -> Installation(InstallKind.APP_IMAGE, image, image).takeIf { canWriteTo(image.parentFile) }
                        program.startsWith("/opt") -> Installation(InstallKind.DEB, program, program)
                        else -> null
                    }
                }
            }
        }

        private fun canWriteTo(folder: File): Boolean = try {
            File.createTempFile("namecraft", null, folder).delete()
        } catch (_: IOException) {
            false
        }
    }
}

/**
 * A running program cannot be replaced, so a small script waits until it has closed. The script
 * swaps the old version for the new one, brings the old one back if that fails, and starts it.
 */
class DesktopUpdateInstaller(
    private val directory: File,
    private val download: UpdateDownload,
    private val installed: Installation? = Installation.find(),
) : UpdateInstaller {
    override val canInstall get() = installed != null

    /** On the same disk as the program, so that the parts only need another name. */
    private val stage = when (installed?.kind) {
        InstallKind.WINDOWS_PORTABLE -> File(installed.place, ".namecraft-update")
        InstallKind.MAC, InstallKind.APP_IMAGE -> File(installed.place.parentFile, ".${installed.place.name}.new")
        else -> null
    }

    private fun name(version: String) = "NameCraft-$version-${installed!!.kind.file}"

    override fun hasDownload(version: String) = installed != null && download.file(name(version)).isFile

    override suspend fun download(version: String, onStep: (InstallStep) -> Unit) {
        try {
            download.fetch(version, name(version), onStep)
        } catch (e: InstallException) {
            throw e.logged()
        }
    }

    override fun cleanUp() {
        stage?.deleteRecursively()
        download.clear()
    }

    override suspend fun install(version: String): InstallStep = withContext(Dispatchers.IO) {
        val file = download.file(name(version))
        try {
            stage?.deleteRecursively()
            when (installed!!.kind) {
                InstallKind.WINDOWS_INSTALLED -> runBatch(INSTALL, "NC_PACKAGE" to file)
                InstallKind.WINDOWS_PORTABLE -> {
                    unpack(file, stage!!)
                    val parts = stage.listFiles()?.singleOrNull { it.isDirectory } ?: throw IOException("Not one folder in $file")
                    if (!File(parts, installed.program.name).isFile) throw IOException("No program in $file")
                    runBatch(SWAP, "NC_NEW" to parts, "NC_OLD" to File(stage, "old"), "NC_STAGE" to stage)
                }
                InstallKind.MAC -> {
                    copyFromImage(file, stage!!)
                    runShell(listOf("open"))
                }
                InstallKind.APP_IMAGE -> {
                    file.copyTo(stage!!)
                    if (!stage.setExecutable(true, false)) throw IOException("Cannot make $stage executable")
                    runShell(emptyList())
                }
                InstallKind.DEB -> {
                    val downloads = File(System.getProperty("user.home"), "Downloads").takeIf { it.isDirectory }
                    val shown = if (downloads == null) file else file.copyTo(File(downloads, file.name), overwrite = true)
                    return@withContext InstallStep.ByHand("sudo apt install \"$shown\"")
                }
            }
            InstallStep.Restarting
        } catch (e: IOException) {
            stage?.deleteRecursively()
            throw InstallException(InstallFailure.REPLACE, e).logged()
        }
    }

    /** The screen only says what it means for the user. */
    private fun InstallException.logged() = also { System.err.println("The update failed: $reason, $cause") }

    private fun unpack(zip: File, target: File) = ZipFile(zip).use { content ->
        for (entry in content.entries()) {
            val file = File(target, entry.name.replace('\\', '/')).normalize()
            if (!file.startsWith(target.normalize())) throw IOException("${entry.name} leads out of the folder")
            if (entry.isDirectory || entry.name.endsWith('\\')) file.mkdirs()
            else {
                file.parentFile.mkdirs()
                content.getInputStream(entry).use { input -> file.outputStream().use(input::copyTo) }
            }
        }
    }

    private fun copyFromImage(image: File, target: File) {
        val mount = File(directory, "mount-${ProcessHandle.current().pid()}").apply { mkdirs() }
        run("hdiutil", "attach", "$image", "-nobrowse", "-readonly", "-mountpoint", "$mount")
        try {
            val app = mount.listFiles()?.singleOrNull { it.extension == "app" } ?: throw IOException("No app in $image")
            run("ditto", "$app", "$target")
            // Apple Silicon starts nothing with a broken signature.
            run("codesign", "--verify", "--deep", "--strict", "$target")
        } finally {
            run("hdiutil", "detach", "$mount", "-force")
            mount.delete()
        }
    }

    private fun run(vararg command: String) {
        val exit = ProcessBuilder(*command)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start().waitFor()
        if (exit != 0) throw IOException("${command.first()} ended with $exit")
    }

    /** Paths travel as variables and never as text of the script, so any character in them is fine. */
    private fun runBatch(script: String, vararg files: Pair<String, File>) {
        directory.mkdirs()
        val file = File(directory, "update.cmd").apply { writeText((WAIT.trimIndent() + "\n" + script.trimIndent()).lines().joinToString("\r\n", postfix = "\r\n")) }
        // Its folder can have any name, so it is not part of the command. Some computers want the dot.
        start(ProcessBuilder("cmd.exe", "/D", "/C", ".\\${file.name}").directory(directory)) {
            for ((name, path) in files) put(name, path.path)
            put("NC_FOLDER", installed!!.place.path)
            put("NC_PROGRAM", installed.program.name)
            put("NC_PID", "${ProcessHandle.current().pid()}")
        }
    }

    private fun runShell(opener: List<String>) = start(
        ProcessBuilder(listOf("sh", "-c", REPLACE, "update", "${ProcessHandle.current().pid()}", installed!!.place.path, stage!!.path) + opener),
    ) {}

    private fun start(builder: ProcessBuilder, variables: MutableMap<String, String>.() -> Unit) {
        builder.environment().run {
            // Left behind by the starter of this program, it would confuse that of the next one.
            remove("_JPACKAGE_LAUNCHER")
            variables()
        }
        builder.redirectInput(ProcessBuilder.Redirect.PIPE)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start()
    }

    private companion object {
        /** Programs of Windows go by their full path, since others may have the same name. */
        const val WAIT = """
            @echo off
            setlocal DisableDelayedExpansion
            set "NC_SYSTEM=%SystemRoot%\System32"
            for /l %%i in (1,1,600) do (
              "%NC_SYSTEM%\tasklist.exe" /fi "PID eq %NC_PID%" /nh 2> nul | "%NC_SYSTEM%\find.exe" " %NC_PID% " > nul || goto closed
              "%NC_SYSTEM%\ping.exe" 127.0.0.1 -n 2 > nul
            )
            exit
            :closed
        """

        /** Windows lets nobody move the folder "runtime" as long as a part of the program runs, so that comes first. */
        const val SWAP = """
            md "%NC_OLD%" > nul 2>&1
            for /l %%i in (1,1,30) do (
              move "%NC_FOLDER%\runtime" "%NC_OLD%\runtime" > nul 2>&1 && goto swap
              "%NC_SYSTEM%\ping.exe" 127.0.0.1 -n 2 > nul
            )
            goto start
            :swap
            move "%NC_FOLDER%\app" "%NC_OLD%\app" > nul 2>&1 || goto back
            move "%NC_FOLDER%\%NC_PROGRAM%" "%NC_OLD%\%NC_PROGRAM%" > nul 2>&1 || goto back
            move "%NC_NEW%\runtime" "%NC_FOLDER%\runtime" > nul 2>&1 || goto back
            move "%NC_NEW%\app" "%NC_FOLDER%\app" > nul 2>&1 || goto back
            move "%NC_NEW%\%NC_PROGRAM%" "%NC_FOLDER%\%NC_PROGRAM%" > nul 2>&1 || goto back
            rd /s /q "%NC_STAGE%" > nul 2>&1
            goto start
            :back
            for %%p in (runtime app) do if exist "%NC_OLD%\%%p" (
              rd /s /q "%NC_FOLDER%\%%p" > nul 2>&1
              move "%NC_OLD%\%%p" "%NC_FOLDER%\%%p" > nul 2>&1
            )
            if exist "%NC_OLD%\%NC_PROGRAM%" move /y "%NC_OLD%\%NC_PROGRAM%" "%NC_FOLDER%\%NC_PROGRAM%" > nul 2>&1
            :start
            start "" /d "%NC_FOLDER%" "%NC_FOLDER%\%NC_PROGRAM%"
        """

        /** Windows asks for the administrator by itself. Whoever says no gets the old version back. */
        const val INSTALL = """
            start "" /wait "%NC_SYSTEM%\msiexec.exe" /i "%NC_PACKAGE%" /passive /norestart
            start "" /d "%NC_FOLDER%" "%NC_FOLDER%\%NC_PROGRAM%"
        """

        const val REPLACE = """
            pid=${'$'}1 place=${'$'}2 new=${'$'}3; shift 3
            while kill -0 "${'$'}pid" 2> /dev/null; do sleep 0.2; done
            rm -rf "${'$'}new.old"
            if mv "${'$'}place" "${'$'}new.old"; then mv "${'$'}new" "${'$'}place" || mv "${'$'}new.old" "${'$'}place"; fi
            if [ -e "${'$'}place" ]; then rm -rf "${'$'}new" "${'$'}new.old"; fi
            exec "${'$'}@" "${'$'}place"
        """
    }
}

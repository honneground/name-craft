package com.namecraft

import com.namecraft.platform.LinuxFolderMenu
import com.namecraft.platform.UserRegistry
import com.namecraft.platform.WindowsFolderMenu
import com.namecraft.platform.windowsCommandLine
import java.lang.foreign.Arena
import java.nio.file.Files
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class FolderMenuTest {
    @Test
    fun explorerCommandsQuoteBothPathsAndCanBeRemoved() = runBlocking {
        if (!System.getProperty("os.name").startsWith("Windows")) return@runBlocking
        val program = "C:\\我的相片\\Name Craft.exe"
        // A temporary key outside Explorer's settings.
        val root = "Software\\NameCraftTest-" + UUID.randomUUID()
        val menu = WindowsFolderMenu(program, root)
        Arena.ofConfined().use { arena ->
            val registry = UserRegistry(arena)
            try {
                assertFalse(menu.enabled())
                menu.setEnabled(true)
                assertTrue(menu.enabled())
                assertEquals("\"$program\" \"%1\\.\"", registry.read("$root\\shell\\NameCraft\\command"))
                assertEquals("\"$program\" \"%V\\.\"", registry.read("$root\\Background\\shell\\NameCraft\\command"))
                menu.setEnabled(false)
                assertFalse(menu.enabled())
            } finally {
                registry.remove(root)
            }
        }
    }

    @Test
    fun windowsTellsHowTheProgramWasStarted() {
        if (!System.getProperty("os.name").startsWith("Windows")) return
        val line = windowsCommandLine()
        assertTrue(line.first().contains("java", ignoreCase = true), line.first())
        assertTrue(line.size > 1)
    }

    @Test
    fun linuxRegistersTheAppImageAsAnOptionForDirectories() = runBlocking {
        val folder = Files.createTempDirectory("folder-menu").toFile()
        try {
            val menu = LinuxFolderMenu("/home/me/100% Name Craft.AppImage", folder)
            assertFalse(menu.enabled())
            menu.setEnabled(true)
            assertTrue(menu.enabled())
            val entry = folder.listFiles()!!.single { it.extension == "desktop" }.readText()
            assertTrue("Exec=\"/home/me/100%% Name Craft.AppImage\" %f" in entry)
            assertTrue("MimeType=inode/directory;" in entry)
            menu.setEnabled(false)
            assertFalse(menu.enabled())
        } finally {
            folder.deleteRecursively()
        }
    }
}

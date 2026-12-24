package com.namecraft

import com.namecraft.engine.DiffAlgorithm
import com.namecraft.engine.TwoPhaseRenameExecutor
import com.namecraft.model.FileItem
import com.namecraft.model.PreviewItem
import com.namecraft.platform.DesktopFileSystem
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DesktopTwoPhaseRenameIntegrationTest {

    private fun withTempDir(block: suspend (Path) -> Unit) = runTest {
        val dir = Files.createTempDirectory("namecraft-test-")
        try {
            block(dir)
        } finally {
            Files.walk(dir)
                .sorted(Comparator.reverseOrder())
                .forEach { Files.deleteIfExists(it) }
        }
    }

    @Test
    fun swapsFilesOnRealDiskAndUndoes() = withTempDir { dir ->
        val a = dir.resolve("a.jpg")
        val b = dir.resolve("b.jpg")
        Files.writeString(a, "CONTENT_A")
        Files.writeString(b, "CONTENT_B")

        val fs = DesktopFileSystem()
        val items = listOf(
            preview(a, "b.jpg", dir),
            preview(b, "a.jpg", dir),
        )
        val exec = TwoPhaseRenameExecutor.execute(items, fs.renameOperations, dir.toString(), "swap1", 1000L)
        assertEquals(2, exec.succeeded)
        assertEquals(0, exec.failed)
        assertEquals("CONTENT_B", Files.readString(dir.resolve("a.jpg")))
        assertEquals("CONTENT_A", Files.readString(dir.resolve("b.jpg")))

        assertNotNull(exec.undoBatch)
        val undo = TwoPhaseRenameExecutor.undo(exec.undoBatch, fs.renameOperations, "swap2", 2000L)
        assertEquals(2, undo.succeeded)
        assertEquals("CONTENT_A", Files.readString(dir.resolve("a.jpg")))
        assertEquals("CONTENT_B", Files.readString(dir.resolve("b.jpg")))
    }

    @Test
    fun performsCaseOnlyRenameOnRealFilesystem() = withTempDir { dir ->
        val upper = dir.resolve("Photo.JPG")
        Files.writeString(upper, "IMG")
        val fs = DesktopFileSystem()
        val exec = TwoPhaseRenameExecutor.execute(
            items = listOf(preview(upper, "photo.jpg", dir)),
            ops = fs.renameOperations,
            rootLabel = dir.toString(),
            token = "case1",
            nowMillis = 1000L,
        )
        assertEquals(1, exec.succeeded)
        val actualNames = Files.list(dir).use { s -> s.map { it.fileName.toString() }.toList() }
        assertEquals(listOf("photo.jpg"), actualNames)
    }

    @Test
    fun scansAndRenamesSubfolderAndChildThenRestores() = withTempDir { dir ->
        val sub = dir.resolve("OldFolder")
        Files.createDirectories(sub)
        val child = sub.resolve("OldFile.txt")
        Files.writeString(child, "HELLO")

        val fs = DesktopFileSystem()
        val scanned = fs.scanRoot(dir.toString(), includeSubfolders = true) {}
        assertEquals(2, scanned.size)
        assertTrue(scanned.any { it.isDirectory && it.name == "OldFolder" })
        assertTrue(scanned.any { !it.isDirectory && it.name == "OldFile.txt" })

        val previewItems = listOf(
            preview(sub, "NewFolder", dir, isDir = true, depth = 0),
            preview(child, "NewFile.txt", sub, isDir = false, depth = 1),
        )
        val exec = TwoPhaseRenameExecutor.execute(previewItems, fs.renameOperations, dir.toString(), "tree1", 1000L)
        assertEquals(2, exec.succeeded)
        assertTrue(Files.exists(dir.resolve("NewFolder/NewFile.txt")))

        val undo = TwoPhaseRenameExecutor.undo(exec.undoBatch!!, fs.renameOperations, "tree2", 2000L)
        assertEquals(2, undo.succeeded)
        assertTrue(Files.exists(dir.resolve("OldFolder/OldFile.txt")))
    }

    private fun preview(
        path: Path,
        newName: String,
        parent: Path,
        isDir: Boolean = false,
        depth: Int = 0,
    ): PreviewItem {
        val oldName = path.fileName.toString()
        val ref = path.toAbsolutePath().normalize().toString()
        val item = FileItem(
            id = ref,
            name = oldName,
            parentRef = parent.toAbsolutePath().normalize().toString(),
            isDirectory = isDir,
            platformRef = ref,
            depth = depth,
        )
        val diff = DiffAlgorithm.diff(oldName, newName)
        return PreviewItem(item, newName, oldName != newName, diff.oldSegments, diff.newSegments, emptyList())
    }
}

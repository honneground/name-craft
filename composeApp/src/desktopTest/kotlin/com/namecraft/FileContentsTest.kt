package com.namecraft

import com.namecraft.model.FileItem
import com.namecraft.platform.DesktopFileSystem
import com.namecraft.platform.decodePicture
import com.namecraft.ui.components.FileContents
import com.namecraft.ui.components.decodeText
import com.namecraft.ui.components.look
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class FileContentsTest {
    private val folder = Files.createTempDirectory("namecraft-look-").toFile()
    private val system = DesktopFileSystem()

    @AfterTest
    fun cleanUp() {
        folder.deleteRecursively()
    }

    private fun file(name: String, bytes: ByteArray) = File(folder, name).run {
        writeBytes(bytes)
        FileItem(path, name, folder.path, sizeBytes = length(), lastModifiedMillis = lastModified())
    }

    private fun look(item: FileItem) = runBlocking { system.look(item) }

    private fun png(width: Int, height: Int): ByteArray = ByteArrayOutputStream().also {
        ImageIO.write(BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", it)
    }.toByteArray()

    /** A JPEG with a note that it has to be turned by a quarter to the right. */
    private fun sideways(width: Int, height: Int): ByteArray {
        val plain = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "jpg", it) }.toByteArray()
        val exif = "Exif\u0000\u0000MM\u0000*\u0000\u0000\u0000\u0008\u0000\u0001\u0001\u0012\u0000\u0003\u0000\u0000\u0000\u0001\u0000\u0006\u0000\u0000\u0000\u0000\u0000\u0000"
            .toByteArray(Charsets.ISO_8859_1)
        val length = exif.size + 2
        return plain.copyOf(2) + byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (length shr 8).toByte(), length.toByte()) + exif + plain.copyOfRange(2, plain.size)
    }

    @Test
    fun picturesAreScaledDownAndUpright() {
        val large = assertNotNull(decodePicture(png(3000, 1500), 1200))
        assertEquals(listOf(3000, 1500, 1200, 600), listOf(large.width, large.height, large.bitmap.width, large.bitmap.height))
        val small = assertNotNull(decodePicture(png(20, 10), 1200))
        assertEquals(20 to 10, small.bitmap.width to small.bitmap.height)
        val turned = assertNotNull(decodePicture(sideways(400, 200), 1200))
        assertEquals(200 to 400, turned.width to turned.height)
        assertEquals(200 to 400, turned.bitmap.width to turned.bitmap.height)
        assertNull(decodePicture("no picture".encodeToByteArray(), 1200))
        assertNull(decodePicture(ByteArray(0), 1200))
        // Cut off or damaged: at worst nothing shows.
        val whole = png(300, 300)
        for (size in listOf(10, 40, whole.size / 2)) decodePicture(whole.copyOf(size), 1200)
    }

    @Test
    fun textsAreToldFromOtherFiles() {
        assertEquals("a\nb\n    c", decodeText("a\r\nb\r\tc".encodeToByteArray(), false))
        assertEquals("Größe 東京", decodeText("\uFEFFGröße 東京".encodeToByteArray(), false))
        assertEquals("Größe 東京", decodeText(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "Größe 東京".toByteArray(Charsets.UTF_16LE), false))
        assertEquals("Größe 東京", decodeText(byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + "Größe 東京".toByteArray(Charsets.UTF_16BE), false))
        val whole = "東京".encodeToByteArray()
        for (size in 4..5) {
            assertEquals("東", decodeText(whole.copyOf(size), isCut = true))
            assertNull(decodeText(whole.copyOf(size), isCut = false))
        }
        assertNull(decodeText(byteArrayOf(80, 75, 3, 4, 0, 0), false))
    }

    @Test
    fun everyKindOfFileGetsAnAnswer() {
        val picture = look(file("a.png", png(30, 20)))
        assertEquals(30, assertIs<FileContents.Image>(picture.contents).picture.width)
        assertEquals("hello", assertIs<FileContents.Text>(look(file("a.txt", "hello".encodeToByteArray())).contents).text)
        val long = assertIs<FileContents.Text>(look(file("long.log", "line\n".repeat(50_000).encodeToByteArray())).contents)
        assertTrue(long.isCut && long.text.length < 20_000)
        assertIs<FileContents.Text>(look(file("icon.svg", "<svg/>".encodeToByteArray())).contents)
        assertIs<FileContents.Text>(look(file("Makefile", "all:".encodeToByteArray())).contents)
        assertEquals(FileContents.Unknown, look(file("broken.jpg", "nothing".encodeToByteArray())).contents)
        assertEquals(FileContents.Unknown, look(file("a.docx", byteArrayOf(80, 75, 3, 4, 0, 0))).contents)
        assertEquals(FileContents.Unknown, look(file("a.zip", byteArrayOf(80, 75))).contents)
        assertEquals(FileContents.Empty, look(file("none.txt", ByteArray(0))).contents)
        assertEquals(FileContents.TooLarge, look(file("huge.png", png(3, 3)).copy(sizeBytes = 1L shl 40)).contents)
        assertEquals(FileContents.Unreadable, look(FileItem(File(folder, "gone.txt").path, "gone.txt", folder.path, sizeBytes = 5)).contents)
        assertEquals(FileContents.Unknown, look(FileItem(folder.path, "folder", folder.parent, isDirectory = true)).contents)
        val photo = look(file("exif.jpg", javaClass.getResourceAsStream("/details/exif.jpg")!!.readAllBytes()))
        assertIs<FileContents.Image>(photo.contents)
        assertNotNull(photo.details?.takenAt)
    }
}

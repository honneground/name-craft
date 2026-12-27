@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.namecraft.platform

import com.namecraft.engine.Comparison
import com.namecraft.engine.FileStamp
import com.namecraft.engine.PartWriter
import com.namecraft.engine.TransferJob
import com.namecraft.engine.TransferOperations
import com.namecraft.model.Destination
import kotlin.js.JsAny
import kotlin.js.JsNumber
import kotlin.js.JsString
import kotlin.js.Promise
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.await
import kotlinx.serialization.json.Json

@JsFun("async (dir) => { const names = []; for await (const name of dir.keys()) names.push(name); return JSON.stringify(names); }")
private external fun jsNames(dir: JsAny): Promise<JsString>

/** `size/modified`, or null when there is no such file. */
@JsFun(
    """(dir, name) => dir.getFileHandle(name).then((handle) => handle.getFile()).then(
        (file) => file.size + '/' + file.lastModified,
        (e) => { if (e.name === 'NotFoundError') return null; throw e; })""",
)
private external fun jsStat(dir: JsAny, name: String): Promise<JsString?>

@JsFun("(dir, name) => dir.getFileHandle(name, { create: true })")
private external fun jsCreate(dir: JsAny, name: String): Promise<JsAny>

@JsFun("(dir, name) => dir.getDirectoryHandle(name, { create: true })")
private external fun jsCreateFolder(dir: JsAny, name: String): Promise<JsAny>

/**
 * Chromium writes to `name.crswap` until a file is closed, and leaves it behind when it is killed.
 * The next ones are called `name.1.crswap` and so on.
 */
@JsFun(
    """async (dir, name) => {
        for (let i = 0; ; i++) {
            try { await dir.removeEntry(name + (i ? '.' + i : '') + '.crswap'); } catch { return null; }
        }
    }""",
)
private external fun jsRemoveSwapFiles(dir: JsAny, name: String): Promise<JsAny?>

@JsFun("(dir, name) => dir.removeEntry(name)")
private external fun jsRemove(dir: JsAny, name: String): Promise<JsAny?>

/**
 * What is written shows up in the file when it is closed, and is lost with the page until then. So
 * the file is closed at every checkpoint and opened again for the next block.
 */
@JsFun(
    """async (fromDir, from, toDir, to, offset) => {
        const file = await (await fromDir.getFileHandle(from)).getFile();
        const handle = await toDir.getFileHandle(to);
        const writer = { file, handle, at: offset, out: null };
        writer.open = async () => {
            writer.out = await handle.createWritable({ keepExistingData: true });
            await writer.out.truncate(writer.at);
            await writer.out.seek(writer.at);
        };
        if ((await handle.getFile()).size > offset) await writer.open();
        return writer;
    }""",
)
private external fun jsOpenWriter(fromDir: JsAny, from: String, toDir: JsAny, to: String, offset: Double): Promise<JsAny>

@JsFun(
    """async (writer, length) => {
        const part = writer.file.slice(writer.at, writer.at + length);
        if (part.size === 0) return 0;
        if (!writer.out) await writer.open();
        await writer.out.write(part);
        writer.at += part.size;
        return part.size;
    }""",
)
private external fun jsCopy(writer: JsAny, length: Int): Promise<JsNumber>

@JsFun("async (writer) => { const out = writer.out; writer.out = null; if (out) await out.close(); }")
private external fun jsCommit(writer: JsAny): Promise<JsAny?>

@JsFun("async (writer) => { const out = writer.out; writer.out = null; if (out) await out.abort().catch(() => {}); }")
private external fun jsAbort(writer: JsAny): Promise<JsAny?>

@JsFun(
    """async (firstDir, first, secondDir, second) => Promise.all([
        firstDir.getFileHandle(first).then((handle) => handle.getFile()),
        secondDir.getFileHandle(second).then((handle) => handle.getFile()),
    ])""",
)
private external fun jsOpenBoth(firstDir: JsAny, first: String, secondDir: JsAny, second: String): Promise<JsAny>

@JsFun(
    """async (files, at, length) => {
        const [a, b] = await Promise.all(files.map((file) => file.slice(at, at + length).arrayBuffer()));
        if (a.byteLength !== b.byteLength) return -1;
        const words = a.byteLength >> 2;
        const x = new Int32Array(a, 0, words), y = new Int32Array(b, 0, words);
        for (let i = 0; i < words; i++) if (x[i] !== y[i]) return -1;
        const u = new Uint8Array(a), v = new Uint8Array(b);
        for (let i = words * 4; i < u.length; i++) if (u[i] !== v[i]) return -1;
        return a.byteLength;
    }""",
)
private external fun jsCompare(files: JsAny, at: Double, length: Int): Promise<JsNumber>

@JsFun("async (handle) => await handle.queryPermission({ mode: 'readwrite' }) === 'granted'")
private external fun jsIsAllowed(handle: JsAny): Promise<JsAny>

/** Asks the user again unless the browser still remembers. Needs a click right before. */
@JsFun(
    """async (handle) => {
        const mode = { mode: 'readwrite' };
        if (await handle.queryPermission(mode) === 'granted') return true;
        return await handle.requestPermission(mode) === 'granted';
    }""",
)
private external fun jsAskAgain(handle: JsAny): Promise<JsAny>

/**
 * Transfers between folders of the device. The browser has no way to move a file to another
 * folder without silently replacing one there, so files are always copied and then deleted.
 */
internal class WebTransfers(private val folders: LocalFolders) : TransferOperations {
    override suspend fun pickDestination(): Destination? = browser {
        val (ref, name) = folders.open() ?: return@browser null
        Destination(ref, name, namesIn(ref) ?: error("This folder cannot be read"))
    }

    override suspend fun namesIn(ref: String): Set<String>? = try {
        folders.at(ref)?.let { Json.decodeFromString<Set<String>>(jsNames(it).await<JsString>().toString()) }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        null
    }

    override suspend fun keepAccess(refs: List<String>) = browser {
        for (root in roots(refs)) folders.at(root)?.let { WebDatabase.put(WebDatabase.FOLDERS, root, it) }
    }

    override suspend fun hasAccess(refs: List<String>): Boolean = browser {
        roots(refs).all { root ->
            val handle = folders.at(root) ?: WebDatabase.get(WebDatabase.FOLDERS, root)
            handle != null && jsIsAllowed(handle).await<JsAny>().toString() == "true"
        }
    }

    override suspend fun regainAccess(refs: List<String>) = browser {
        for (root in roots(refs)) {
            val handle = folders.at(root) ?: WebDatabase.get(WebDatabase.FOLDERS, root)
                ?: error("The browser has forgotten the folder. Stop here and open it again.")
            val isAllowed = try {
                jsAskAgain(handle).await<JsAny>().toString() == "true"
            } catch (_: Throwable) {
                false
            }
            if (!isAllowed) error("The browser needs your permission for the folder \"${folders.nameOf(handle)}\". Press Continue again.")
            folders.remember(root, handle)
        }
    }

    override suspend fun releaseAccess(refs: List<String>) = browser {
        for (root in roots(refs)) WebDatabase.delete(WebDatabase.FOLDERS, root)
    }

    private fun roots(refs: List<String>) = refs.filter(folders::owns).map { it.substringBefore('/') }.distinct()

    override suspend fun stat(itemRef: String): FileStamp? = browser {
        val (folder, name) = place(itemRef)
        jsStat(folder, name).await<JsString?>()?.toString()?.split('/')?.let { (size, modified) ->
            FileStamp(size.toLong(), modified.toDouble().toLong())
        }
    }

    override suspend fun child(folderRef: String, name: String): String? {
        val ref = "$folderRef/$name"
        return ref.takeIf { stat(it) != null }
    }

    override suspend fun subfolder(folderRef: String, name: String): String? = browser {
        "$folderRef/$name".takeIf { folders.at(it) != null }
    }

    override suspend fun createFolder(folderRef: String, name: String): String = browser {
        val ref = "$folderRef/$name"
        folders.remember(ref, jsCreateFolder(place(ref).first, name).await<JsAny>())
        ref
    }

    override suspend fun removeEmptyFolder(ref: String, parentRef: String) = browser {
        val (folder, name) = place(ref)
        // The browser refuses when anything is in it.
        jsRemove(folder, name).await<JsAny?>().ignore()
        folders.forget(ref)
    }

    override suspend fun moveDirectly(itemRef: String, itemFolderRef: String, folderRef: String, newName: String): String? = null

    override suspend fun createPart(folderRef: String, name: String): String = browser {
        val ref = "$folderRef/$name"
        if (stat(ref) != null) error("'$name' already exists")
        jsCreate(place(ref).first, name).await<JsAny>()
        ref
    }

    /** Opening a file again copies what it holds, so the distance grows with the file. */
    override fun checkpointAfter(offset: Long): Long = maxOf(64L * 1024 * 1024, offset)

    override suspend fun openWriter(itemRef: String, partRef: String, offset: Long): PartWriter = browser {
        val (fromFolder, from) = place(itemRef)
        val (toFolder, to) = place(partRef)
        val writer = jsOpenWriter(fromFolder, from, toFolder, to, offset.toDouble()).await<JsAny>()
        object : PartWriter {
            override suspend fun copy(length: Int): Int = browser { jsCopy(writer, length).await<JsNumber>().toInt() }
            override suspend fun commit() = browser { jsCommit(writer).await<JsAny?>().ignore() }
            override suspend fun close() = browser { jsAbort(writer).await<JsAny?>().ignore() }
        }
    }

    override suspend fun openComparison(firstRef: String, secondRef: String, offset: Long): Comparison = browser {
        val (firstFolder, first) = place(firstRef)
        val (secondFolder, second) = place(secondRef)
        val files = jsOpenBoth(firstFolder, first, secondFolder, second).await<JsAny>()
        object : Comparison {
            private var at = offset
            override suspend fun next(length: Int): Int = browser {
                jsCompare(files, at.toDouble(), length).await<JsNumber>().toInt().also { if (it > 0) at += it }
            }
            override suspend fun close() = Unit
        }
    }

    override suspend fun publish(partRef: String, folderRef: String, newName: String): String {
        removeSwapFiles(partRef)
        return folders.rename(partRef, newName).getOrElse { throw Exception(it.message) }
    }

    /** Only those of part files: beside other files they may be somebody else's. */
    private suspend fun removeSwapFiles(ref: String) = browser {
        val (folder, name) = place(ref)
        if (name.startsWith(TransferJob.PART_PREFIX)) jsRemoveSwapFiles(folder, name).await<JsAny?>().ignore()
    }

    override suspend fun delete(itemRef: String, folderRef: String) = browser {
        removeSwapFiles(itemRef)
        val (folder, name) = place(itemRef)
        jsRemove(folder, name).await<JsAny?>().ignore()
    }

    private suspend fun place(ref: String): Pair<JsAny, String> {
        val folder = folders.at(ref.substringBeforeLast('/')) ?: error("the folder is no longer open")
        return folder to ref.substringAfterLast('/')
    }

    private fun Any?.ignore() = Unit
}

/** Errors of the browser are no [Exception], and everything else expects one. */
internal suspend fun <T> browser(block: suspend () -> T): T = try {
    block()
} catch (e: Exception) {
    throw e
} catch (e: Throwable) {
    throw Exception(e.message ?: "the browser refused it")
}

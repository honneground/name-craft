@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.namecraft.platform

import com.namecraft.engine.ByteSource
import com.namecraft.engine.DetailsReader
import com.namecraft.engine.RenameOperations
import com.namecraft.model.FileDetails
import com.namecraft.model.FileItem
import kotlin.js.JsAny
import kotlin.js.JsString
import kotlin.js.Promise
import kotlinx.coroutines.await
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/** Chromium can rename files in a folder the user picked; Firefox and Safari cannot open one. */
@JsFun("() => 'showDirectoryPicker' in window && 'move' in (window.FileSystemFileHandle || {prototype: {}}).prototype")
private external fun jsCanOpenFolders(): Boolean

/** Resolves to null when the user closes the dialog. */
@JsFun(
    """() => window.showDirectoryPicker({ mode: 'readwrite' }).catch((e) => {
        if (e.name === 'AbortError') return null;
        throw e;
    })""",
)
private external fun jsPickFolder(): Promise<JsAny?>

@JsFun("(handle) => handle.name")
private external fun jsName(handle: JsAny): String

/** Entries as JSON: `[name, isDirectory, size, lastModified]`. Unreadable files are listed without details. */
@JsFun(
    """async (dir) => {
        const found = [];
        for await (const handle of dir.values()) found.push(handle);
        const out = [];
        for (let i = 0; i < found.length; i += 64) {
            out.push(...await Promise.all(found.slice(i, i + 64).map(async (handle) => {
                if (handle.kind === 'directory') return [handle.name, true, 0, 0];
                const file = await handle.getFile().catch(() => null);
                return [handle.name, false, file ? file.size : 0, file ? file.lastModified : 0];
            })));
        }
        return JSON.stringify(out);
    }""",
)
private external fun jsList(dir: JsAny): Promise<JsString>

@JsFun("(dir, name) => dir.getDirectoryHandle(name)")
private external fun jsSubfolder(dir: JsAny, name: String): Promise<JsAny>

@JsFun("(dir, name) => dir.getFileHandle(name).then((handle) => handle.getFile())")
private external fun jsFile(dir: JsAny, name: String): Promise<JsAny>

/** One character per byte, which crosses over to Wasm in one go. */
@JsFun(
    """async (file, offset, length) => {
        const bytes = new Uint8Array(await file.slice(offset, offset + length).arrayBuffer());
        let text = '';
        for (let i = 0; i < bytes.length; i += 8192) text += String.fromCharCode.apply(null, bytes.subarray(i, i + 8192));
        return text;
    }""",
)
private external fun jsRead(file: JsAny, offset: Double, length: Int): Promise<JsString>

/** Anything but "not found" counts as taken, for example a folder with that name. */
@JsFun(
    """(dir, name) => dir.getFileHandle(name).then(() => true, (e) => {
        if (e.name === 'NotFoundError') return false;
        if (e.name === 'TypeMismatchError') return true;
        throw e;
    })""",
)
private external fun jsHasEntry(dir: JsAny, name: String): Promise<JsAny>

/** `move` replaces an existing file without a word, so the name is checked right before. */
@JsFun(
    """async (dir, from, to) => {
        const file = await dir.getFileHandle(from).catch((e) => {
            throw e.name === 'NotFoundError' ? new Error('the item no longer exists') : e;
        });
        const taken = await dir.getFileHandle(to).then(() => true, (e) => {
            if (e.name === 'NotFoundError') return false;
            if (e.name === 'TypeMismatchError') return true;
            if (e.name === 'TypeError') throw new Error("the browser does not allow the name '" + to + "'");
            throw e;
        });
        if (taken) throw new Error("'" + to + "' already exists");
        await file.move(to).catch((e) => {
            if (e.name === 'NotAllowedError') throw new Error('the browser was not allowed to change files in this folder');
            throw new Error(e.message || e.name);
        });
    }""",
)
private external fun jsRename(dir: JsAny, from: String, to: String): Promise<JsAny?>

/**
 * Folders on the device, reached through the File System Access API. The browser hands out handles
 * instead of paths, so refs are made up here: `folder:mb2k1/Trips/IMG_1.jpg`. They end with the page,
 * except for an unfinished transfer, whose folders [WebTransfers] keeps.
 */
internal class LocalFolders : RenameOperations {
    private val folders = HashMap<String, JsAny>()
    private var opened = 0

    val isSupported: Boolean = jsCanOpenFolders()

    fun owns(ref: String) = ref.startsWith(PREFIX)

    /** The ref and the name of a folder the user picks. */
    suspend fun open(): Pair<String, String>? {
        val handle = jsPickFolder().await<JsAny?>() ?: return null
        // Not to be mistaken for a folder of an earlier visit.
        val rootRef = "$PREFIX${currentTimeMillis().toString(36)}-${++opened}"
        folders[rootRef] = handle
        return rootRef to jsName(handle)
    }

    fun remember(ref: String, handle: JsAny) {
        folders[ref] = handle
    }

    fun forget(ref: String) {
        folders.remove(ref)
    }

    fun nameOf(handle: JsAny) = jsName(handle)

    /** Also finds subfolders that were not listed; null for a folder that is not open or gone. */
    suspend fun at(ref: String): JsAny? {
        folders[ref]?.let { return it }
        if ('/' !in ref) return null
        val parent = at(ref.substringBeforeLast('/')) ?: return null
        return try {
            jsSubfolder(parent, ref.substringAfterLast('/')).await<JsAny>().also { folders[ref] = it }
        } catch (_: Throwable) {
            currentCoroutineContext().ensureActive()
            null
        }
    }

    suspend fun pick(includeSubfolders: Boolean, onProgress: (Int) -> Unit): PickedSource? {
        val (rootRef, name) = open() ?: return null
        return PickedSource(
            rootRef = rootRef,
            label = name,
            items = scan(rootRef, includeSubfolders, onProgress),
            note = "The files on your device are renamed. Undo works until you close this page.",
            canRenameFolders = false,
        )
    }

    suspend fun scan(rootRef: String, includeSubfolders: Boolean, onProgress: (Int) -> Unit): List<FileItem> {
        val items = mutableListOf<FileItem>()
        val pending = ArrayDeque(listOf(rootRef to 0))
        val rootName = folders[rootRef]?.let(::jsName) ?: ""
        while (pending.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val (folderRef, depth) = pending.removeFirst()
            val folder = folders[folderRef] ?: continue
            val listing = try {
                jsList(folder).await<JsString>().toString()
            } catch (e: Throwable) {
                currentCoroutineContext().ensureActive()
                // Without its root there is nothing to show; a locked subfolder is just left out.
                if (folderRef == rootRef) throw IllegalStateException("This folder can no longer be read. Open it again.") else continue
            }
            for (entry in Json.parseToJsonElement(listing).jsonArray) {
                val (name, isDirectory, size, modified) = entry.jsonArray.map { it.jsonPrimitive }
                val ref = "$folderRef/${name.content}"
                val modifiedMillis = modified.double.toLong()
                items += FileItem(
                    id = ref,
                    name = name.content,
                    parentRef = folderRef,
                    relativeParentPath = folderRef.removePrefix(rootRef).removePrefix("/"),
                    parentPath = rootName + folderRef.removePrefix(rootRef),
                    isDirectory = isDirectory.boolean,
                    isHidden = name.content.startsWith('.'),
                    sizeBytes = size.double.toLong(),
                    lastModifiedMillis = modifiedMillis,
                    createdMillis = modifiedMillis,
                    platformRef = ref,
                    depth = depth,
                )
                if (isDirectory.boolean && includeSubfolders) {
                    try {
                        folders[ref] = jsSubfolder(folder, name.content).await()
                        pending += ref to depth + 1
                    } catch (_: Throwable) {
                        // Listed, but its contents are out of reach.
                        currentCoroutineContext().ensureActive()
                    }
                }
            }
            onProgress(items.size)
        }
        return items
    }

    suspend fun readDetails(item: FileItem): FileDetails? {
        val folder = folders[item.parentRef] ?: return null
        val file = jsFile(folder, item.name).await<JsAny>()
        val source = object : ByteSource {
            override val size = item.sizeBytes
            override suspend fun read(offset: Long, length: Int) = readBytes(file, offset, length)
        }
        return DetailsReader.read(source, ::utcOffsetMillis)
    }

    suspend fun readStart(item: FileItem, limit: Int): ByteArray? {
        val folder = folders[item.parentRef] ?: return null
        return readBytes(jsFile(folder, item.name).await<JsAny>(), 0, limit)
    }

    suspend fun readAll(item: FileItem, onPart: suspend (bytes: ByteArray, length: Int) -> Unit): Boolean {
        val folder = folders[item.parentRef] ?: return false
        val file = jsFile(folder, item.name).await<JsAny>()
        var offset = 0L
        while (offset < item.sizeBytes) {
            currentCoroutineContext().ensureActive()
            val part = readBytes(file, offset, 1024 * 1024)
            if (part.isEmpty()) return false
            onPart(part, part.size)
            offset += part.size
        }
        return true
    }

    private suspend fun readBytes(file: JsAny, offset: Long, length: Int): ByteArray {
        val text = jsRead(file, offset.toDouble(), length).await<JsString>().toString()
        return ByteArray(text.length) { text[it].code.toByte() }
    }

    override suspend fun rename(itemRef: String, newName: String): Result<String> = try {
        val parentRef = itemRef.substringBeforeLast('/')
        val folder = folders[parentRef] ?: error("the folder is no longer open")
        jsRename(folder, itemRef.substringAfterLast('/'), newName).await<JsAny?>()
        Result.success("$parentRef/$newName")
    } catch (e: Throwable) {
        Result.failure(e)
    }

    override suspend fun exists(itemRef: String): Boolean {
        val folder = folders[itemRef.substringBeforeLast('/')] ?: return false
        return try {
            jsHasEntry(folder, itemRef.substringAfterLast('/')).await<JsAny>().toString() == "true"
        } catch (_: Throwable) {
            // Not readable is not the same as gone: the rename then fails and Undo stays available.
            true
        }
    }

    override suspend fun resolveChildRef(parentRef: String, name: String): String = "$parentRef/$name"

    override suspend fun parentRefOf(itemRef: String): String = itemRef.substringBeforeLast('/')

    private companion object {
        const val PREFIX = "folder:"
    }
}

@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.namecraft.platform

import kotlin.js.JsAny
import kotlin.js.JsString
import kotlin.js.Promise
import kotlinx.coroutines.await
import kotlinx.serialization.json.Json

@JsFun(
    """() => globalThis.nameCraftDatabase ||= new Promise((resolve, reject) => {
        const request = indexedDB.open('namecraft', 1);
        request.onupgradeneeded = () => {
            request.result.createObjectStore('folders');
            request.result.createObjectStore('logs');
        };
        request.onsuccess = () => resolve(request.result);
        request.onerror = () => reject(request.error);
    })""",
)
private external fun jsDatabase(): Promise<JsAny>

/** Done once it is on the disk, not just on its way there. */
@JsFun(
    """(db, store, key, value) => new Promise((resolve, reject) => {
        const change = db.transaction(store, 'readwrite', { durability: 'strict' });
        change.oncomplete = () => resolve(null);
        change.onerror = change.onabort = () => reject(change.error);
        change.objectStore(store).put(value, key);
    })""",
)
private external fun jsPut(db: JsAny, store: String, key: String, value: JsAny): Promise<JsAny?>

@JsFun(
    """(db, store, key) => new Promise((resolve, reject) => {
        const request = db.transaction(store).objectStore(store).get(key);
        request.onsuccess = () => resolve(request.result ?? null);
        request.onerror = () => reject(request.error);
    })""",
)
private external fun jsGet(db: JsAny, store: String, key: String): Promise<JsAny?>

/** Everything whose key starts with [prefix]. */
@JsFun(
    """(db, store, prefix) => new Promise((resolve, reject) => {
        const request = db.transaction(store).objectStore(store).getAll(IDBKeyRange.bound(prefix, prefix + '\uffff'));
        request.onsuccess = () => resolve(JSON.stringify(request.result));
        request.onerror = () => reject(request.error);
    })""",
)
private external fun jsGetAll(db: JsAny, store: String, prefix: String): Promise<JsString>

@JsFun(
    """(db, store, prefix) => new Promise((resolve, reject) => {
        const change = db.transaction(store, 'readwrite', { durability: 'strict' });
        change.oncomplete = () => resolve(null);
        change.onerror = change.onabort = () => reject(change.error);
        change.objectStore(store).delete(IDBKeyRange.bound(prefix, prefix + '\uffff'));
    })""",
)
private external fun jsDelete(db: JsAny, store: String, prefix: String): Promise<JsAny?>

/** Resolves to a function that gives the lock back, or to null when another tab has it. A closed tab has none. */
@JsFun(
    """(name) => new Promise((resolve, reject) => {
        const free = navigator.locks.request(name, { ifAvailable: true }, (lock) => {
            if (!lock) { resolve(null); return; }
            return new Promise((release) => resolve(() => { release(); return free; }));
        });
        free.catch(reject);
    })""",
)
private external fun jsLock(name: String): Promise<JsAny?>

/** Waits until the lock is really free, which is a moment later. */
@JsFun("(release) => release().then(() => null)")
private external fun jsRelease(release: JsAny): Promise<JsAny?>

/** What has to outlive the page and cannot be kept as text, or changes too often for that. */
internal object WebDatabase {
    const val FOLDERS = "folders"
    private const val LOGS = "logs"

    private suspend fun open(): JsAny = jsDatabase().await()

    suspend fun put(store: String, key: String, value: JsAny) {
        jsPut(open(), store, key, value).await<JsAny?>()
    }

    suspend fun get(store: String, key: String): JsAny? = jsGet(open(), store, key).await()

    suspend fun delete(store: String, key: String) {
        jsDelete(open(), store, key).await<JsAny?>()
    }

    private suspend fun lines(key: String): List<String> =
        Json.decodeFromString(jsGetAll(open(), LOGS, "$key/").await<JsString>().toString())

    private suspend fun release(lock: JsAny) {
        jsRelease(lock).await<JsAny?>()
    }

    suspend fun openLog(key: String, keep: Boolean): AppendLog? {
        val lock = try {
            jsLock("namecraft-$key").await<JsAny?>()
        } catch (_: Throwable) {
            return null
        } ?: throw LogBusyException()
        return try {
            var count = if (keep) lines(key).size else 0
            if (!keep) delete(LOGS, "$key/")
            object : AppendLog {
                // Every line is on the disk before the next step, so none is ever cut off.
                override suspend fun append(line: String, durable: Boolean) = browser {
                    put(LOGS, "$key/${(count++).toString().padStart(9, '0')}", line.toJsString())
                }
                override suspend fun close() = release(lock)
                override suspend fun discard() {
                    delete(LOGS, "$key/")
                    release(lock)
                }
            }
        } catch (_: Throwable) {
            release(lock)
            null
        }
    }

    suspend fun readLeftoverLog(key: String): List<String>? = ifUnused(key) { lines(key).ifEmpty { null } }

    suspend fun deleteLeftoverLog(key: String) {
        ifUnused(key) { delete(LOGS, "$key/") }
    }

    private suspend fun <T> ifUnused(key: String, block: suspend () -> T): T? {
        val lock = try {
            jsLock("namecraft-$key").await<JsAny?>()
        } catch (_: Throwable) {
            null
        } ?: return null
        return try {
            block()
        } catch (_: Throwable) {
            null
        } finally {
            release(lock)
        }
    }
}

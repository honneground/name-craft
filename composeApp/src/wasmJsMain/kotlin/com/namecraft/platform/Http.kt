@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.namecraft.platform

import kotlin.js.Promise
import kotlinx.browser.window
import kotlinx.coroutines.await

@JsFun(
    """(url) => fetch(url, { cache: "no-store", signal: AbortSignal.timeout(10000) })
    .then((reply) => reply.text().then((body) => reply.status + "\n" + body))""",
)
private external fun jsGet(url: String): Promise<JsString>

actual suspend fun httpGet(url: String): HttpReply {
    val reply = jsGet(url).await<JsString>().toString()
    return HttpReply(reply.substringBefore('\n').toInt(), reply.substringAfter('\n'))
}

actual fun reloadApp() = window.location.reload()

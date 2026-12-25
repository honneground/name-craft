package com.namecraft

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import kotlinx.browser.document

/** Has the browser ask before the page closes. Closing halfway would leave some files with their old names. */
@OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
@JsFun("(busy) => { window.onbeforeunload = busy ? (event) => { event.preventDefault(); } : null; }")
private external fun keepPageOpen(busy: Boolean)

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val container = document.getElementById("ComposeTarget") ?: document.body ?: return
    ComposeViewport(container) {
        val controller = rememberNameCraftController()
        val state by controller.state.collectAsState()
        LaunchedEffect(state.isExecuting) { keepPageOpen(state.isExecuting) }
        App(controller)
    }
}

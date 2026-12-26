package com.namecraft.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.namecraft.engine.NameListMatch
import com.namecraft.i18n.BatchStrings
import com.namecraft.i18n.LocalAppStrings
import com.namecraft.model.PreviewItem
import com.namecraft.model.splitName
import com.namecraft.ui.theme.LocalUi
import com.namecraft.ui.theme.Motion

/** Dialogs open in a layer of their own, which would drop the interface size chosen in the settings. */
@Composable
internal fun AppDialog(
    onDismissRequest: () -> Unit,
    title: String,
    text: @Composable () -> Unit,
    dismissButton: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val scaled: @Composable (@Composable () -> Unit) -> Unit = { content ->
        CompositionLocalProvider(LocalDensity provides density, LocalInContainer provides false, content = content)
    }
    // Dialogs only appear by themselves on Android.
    val scale = remember { Animatable(0.88f) }
    LaunchedEffect(Unit) { scale.animateTo(1f, Motion.lively()) }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        modifier = Modifier.graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
            alpha = ((scale.value - 0.88f) / 0.08f).coerceIn(0f, 1f)
        },
        title = { scaled { Text(title, style = MaterialTheme.typography.titleLarge) } },
        text = { scaled(text) },
        dismissButton = { scaled(dismissButton) },
        confirmButton = { scaled(confirmButton) },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 0.dp,
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AppDialog(
        onDismissRequest = onDismiss,
        title = title,
        text = { Text(body) },
        dismissButton = { AppButton(LocalAppStrings.current.cancel, onDismiss) },
        confirmButton = { AppButton(confirmLabel, onConfirm, kind = ButtonKind.PRIMARY) },
    )
}

@Composable
fun PresetDeleteDialog(
    presetName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalAppStrings.current
    AppDialog(
        onDismissRequest = onDismiss,
        title = s.presetDeleteTitle(presetName),
        text = { Text(s.presetDeleteBody) },
        dismissButton = { AppButton(s.cancel, onDismiss) },
        confirmButton = {
            AppButton(s.presetDelete, onConfirm, kind = ButtonKind.DANGER)
        },
    )
}

@Composable
fun PresetNameDialog(
    title: String,
    initialName: String = "",
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalAppStrings.current
    var name by remember(initialName) { mutableStateOf(initialName) }
    AppDialog(
        onDismissRequest = onDismiss,
        title = title,
        text = {
            AppTextField(
                value = name,
                onValueChange = { name = it },
                label = s.presetNameLabel,
                placeholder = "Camera Cleanup",
            )
        },
        dismissButton = { AppButton(s.cancel, onDismiss) },
        confirmButton = {
            AppButton(s.save, { onConfirm(name) }, kind = ButtonKind.PRIMARY, enabled = name.isNotBlank())
        },
    )
}

@Composable
fun PresetJsonImportDialog(
    errorText: String?,
    onImport: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalAppStrings.current
    var rawJson by remember { mutableStateOf("") }
    AppDialog(
        onDismissRequest = onDismiss,
        title = s.presetImport,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AppTextField(
                    value = rawJson,
                    onValueChange = { rawJson = it },
                    label = s.presetJsonLabel,
                    placeholder = """{"version":1,"presets":[...]}""",
                    isError = errorText != null,
                    singleLine = false,
                    minLines = 5,
                    fontFamily = FontFamily.Monospace,
                )
                if (errorText != null) {
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        dismissButton = { AppButton(s.cancel, onDismiss) },
        confirmButton = {
            AppButton(s.apply, { onImport(rawJson) }, kind = ButtonKind.PRIMARY, enabled = rawJson.isNotBlank())
        },
    )
}

@Composable
fun NameEditDialog(entry: PreviewItem, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    // The part before the extension is what people come to change.
    var name by remember { mutableStateOf(TextFieldValue(entry.newName, TextRange(0, splitName(entry.newName, entry.item.isDirectory).first.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    fun confirm() {
        if (name.text.isNotBlank()) onConfirm(name.text)
    }
    AppDialog(
        onDismissRequest = onDismiss,
        title = BatchStrings.EDIT_NAME,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(entry.item.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent {
                        if (it.key == Key.Enter && it.type == KeyEventType.KeyDown) confirm()
                        it.key == Key.Enter
                    },
                    label = { Text(BatchStrings.EDIT_NAME_LABEL) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = LocalUi.current.nameFont),
                    shape = LocalUi.current.shapes.field,
                    // Filled like the other fields, without the line below.
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceBright,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceBright,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                )
            }
        },
        dismissButton = { AppButton(LocalAppStrings.current.cancel, onDismiss) },
        confirmButton = { AppButton(LocalAppStrings.current.apply, ::confirm, kind = ButtonKind.PRIMARY, enabled = name.text.isNotBlank()) },
    )
}

@Composable
fun NameListDialog(match: (String, Boolean) -> NameListMatch, itemCount: Int, onApply: (NameListMatch) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var keepExtensions by remember { mutableStateOf(true) }
    val found = remember(text, keepExtensions) { match(text, keepExtensions) }
    AppDialog(
        onDismissRequest = onDismiss,
        title = BatchStrings.NAME_LIST,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.heightIn(max = 260.dp),
                    label = BatchStrings.NAME_LIST_LABEL,
                    singleLine = false,
                    minLines = 8,
                    isName = true,
                )
                CheckOption(BatchStrings.KEEP_EXTENSIONS, keepExtensions, { keepExtensions = it })
                if (text.isNotBlank()) {
                    HintText(
                        if (found.isPairs) BatchStrings.listByName(found.names.size, found.lineCount)
                        else BatchStrings.listByOrder(found.lineCount, itemCount),
                    )
                }
            }
        },
        dismissButton = { AppButton(LocalAppStrings.current.cancel, onDismiss) },
        confirmButton = {
            AppButton(LocalAppStrings.current.apply, { onApply(found) }, kind = ButtonKind.PRIMARY, enabled = found.names.isNotEmpty())
        },
    )
}

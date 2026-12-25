package com.namecraft.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.namecraft.engine.DateFormatter
import com.namecraft.i18n.LocalAppStrings
import com.namecraft.model.ActivityLogEntry
import com.namecraft.model.LogLevel

/** Dialogs open in a layer of their own, which would drop the interface size chosen in the settings. */
@Composable
private fun AppDialog(
    onDismissRequest: () -> Unit,
    title: String,
    text: @Composable () -> Unit,
    dismissButton: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val scaled: @Composable (@Composable () -> Unit) -> Unit = { content ->
        CompositionLocalProvider(LocalDensity provides density, content = content)
    }
    AlertDialog(
        onDismissRequest = onDismissRequest,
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
fun ActivityLogDialog(
    entries: List<ActivityLogEntry>,
    onCopyLog: () -> Unit,
    onClearLog: () -> Unit,
    onDismiss: () -> Unit,
) {
    val s = LocalAppStrings.current
    AppDialog(
        onDismissRequest = onDismiss,
        title = s.activityLog,
        text = {
            if (entries.isEmpty()) {
                Text(s.activityLogEmpty, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(entries, key = { it.id }) { entry ->
                        val levelColor = when (entry.level) {
                            LogLevel.SUCCESS -> MaterialTheme.colorScheme.primary
                            LogLevel.WARNING -> MaterialTheme.colorScheme.tertiary
                            LogLevel.ERROR -> MaterialTheme.colorScheme.error
                            LogLevel.INFO -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = entry.level.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = levelColor,
                                )
                                Text(
                                    text = "${DateFormatter.localIsoDate(entry.timestampMillis)} ${DateFormatter.localTimeOfDay(entry.timestampMillis)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = "${entry.sourceName} → ${entry.targetName}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            )
                            Text(
                                text = entry.message,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            HorizontalDivider(
                                modifier = Modifier.padding(top = 4.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                            )
                        }
                    }
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (entries.isNotEmpty()) {
                    AppButton(s.clearRules, onClearLog, kind = ButtonKind.PLAIN)
                    AppButton(s.copyLog, onCopyLog, kind = ButtonKind.PLAIN)
                }
            }
        },
        confirmButton = {
            AppButton(s.close, onDismiss, kind = ButtonKind.PRIMARY)
        },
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

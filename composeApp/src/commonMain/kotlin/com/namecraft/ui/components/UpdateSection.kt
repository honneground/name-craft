package com.namecraft.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.namecraft.APP_VERSION
import com.namecraft.engine.SizeFormatter
import com.namecraft.engine.UpdateFailure
import com.namecraft.engine.UpdateStatus
import com.namecraft.i18n.LocalAppStrings
import com.namecraft.i18n.SettingsStrings
import com.namecraft.model.SizeFormat
import com.namecraft.platform.InstallFailure
import com.namecraft.platform.InstallStep
import com.namecraft.platform.reloadApp
import com.namecraft.state.UpdateChecker
import com.namecraft.ui.theme.LocalUi
import com.namecraft.ui.theme.Motion

/** What the last check has found, with the button for the next step. */
@Composable
internal fun UpdateSegment(status: UpdateStatus, isWeb: Boolean, onCheck: () -> Unit, onShow: () -> Unit) {
    Segment(Modifier) {
        val (title, hint) = when (status) {
            UpdateStatus.NotChecked, UpdateStatus.Checking ->
                SettingsStrings.UPDATES to if (isWeb) SettingsStrings.UPDATES_HINT_WEB else SettingsStrings.UPDATES_HINT
            UpdateStatus.UpToDate -> SettingsStrings.UPDATES_NONE to null
            UpdateStatus.NothingPublished -> SettingsStrings.UPDATES_UNPUBLISHED to null
            is UpdateStatus.Available -> SettingsStrings.updateAvailable(status.version) to SettingsStrings.updateVersions(APP_VERSION, status.version, status.date)
            is UpdateStatus.Failed -> SettingsStrings.UPDATES_FAILED to when (status.reason) {
                UpdateFailure.UNREACHABLE -> SettingsStrings.UPDATES_UNREACHABLE
                UpdateFailure.TOO_MANY_REQUESTS -> SettingsStrings.UPDATES_TOO_MANY
                UpdateFailure.UNREADABLE -> SettingsStrings.UPDATES_UNREADABLE
            }
        }
        SettingLabel(title, hint, Modifier.weight(1f))
        when (status) {
            is UpdateStatus.Available -> AppButton(SettingsStrings.UPDATES_INSTALL, onShow, kind = ButtonKind.PRIMARY)
            UpdateStatus.Checking -> AppButton(SettingsStrings.UPDATES_CHECKING, {}, enabled = false)
            UpdateStatus.NotChecked -> AppButton(SettingsStrings.UPDATES_CHECK, onCheck)
            else -> AppButton(SettingsStrings.UPDATES_AGAIN, onCheck)
        }
    }
}

@Composable
fun UpdateDialog(update: UpdateStatus.Available, step: InstallStep, updates: UpdateChecker, isIdle: Boolean, onCopy: (String) -> Unit) {
    val browser = LocalUriHandler.current
    val url = update.url
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val isLoading = step is InstallStep.Downloading || step == InstallStep.Verifying
    var copied by remember(step) { mutableStateOf(false) }
    AppDialog(
        onDismissRequest = updates::dismiss,
        title = SettingsStrings.updateAvailable(update.version),
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(SettingsStrings.updateVersions(APP_VERSION, update.version, update.date), style = MaterialTheme.typography.titleSmall, color = quiet)
                if (update.notes.isNotEmpty()) {
                    Text(
                        text = update.notes,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .clip(LocalUi.current.shapes.card)
                            .background(MaterialTheme.colorScheme.surfaceBright)
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Column(Modifier.fillMaxWidth().animateContentSize(Motion.calm()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (url == null) Text(SettingsStrings.updateByReload(APP_VERSION)) else InstallProgress(step, isIdle)
                    // The way that always works.
                    if (url != null && step is InstallStep.Failed) {
                        AppButton(SettingsStrings.UPDATES_PAGE, { runCatching { browser.openUri(url) } }, kind = ButtonKind.SECONDARY)
                    }
                }
            }
        },
        dismissButton = {
            if (isLoading) AppButton(LocalAppStrings.current.cancel, updates::cancelInstall, enabled = step is InstallStep.Downloading)
            else if (step != InstallStep.Restarting) {
                AppButton(if (step is InstallStep.ByHand) LocalAppStrings.current.close else SettingsStrings.UPDATES_LATER, updates::dismiss)
            }
        },
        confirmButton = {
            @Composable
            fun primary(label: String, enabled: Boolean = true, onClick: () -> Unit) = AppButton(label, onClick, kind = ButtonKind.PRIMARY, enabled = enabled)
            when {
                url == null -> primary(SettingsStrings.UPDATES_RELOAD, isIdle, ::reloadApp)
                !updates.canInstall -> primary(SettingsStrings.UPDATES_PAGE) {
                    runCatching { browser.openUri(url) }
                    updates.dismiss()
                }
                step == InstallStep.NotStarted -> primary(SettingsStrings.UPDATES_DOWNLOAD, isIdle, updates::install)
                step is InstallStep.Failed -> primary(SettingsStrings.UPDATES_TRY_AGAIN, isIdle, updates::install)
                step == InstallStep.NeedsPermission -> primary(SettingsStrings.UPDATES_ALLOW, onClick = updates::askForPermission)
                step == InstallStep.Confirming -> primary(SettingsStrings.UPDATES_INSTALL_NOW, isIdle, updates::install)
                step is InstallStep.ByHand -> primary(if (copied) SettingsStrings.UPDATES_COPIED else SettingsStrings.UPDATES_COPY) {
                    onCopy(step.command)
                    copied = true
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InstallProgress(step: InstallStep, isIdle: Boolean) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    when (step) {
        InstallStep.NotStarted -> Text(if (isIdle) SettingsStrings.UPDATES_KEEPS else SettingsStrings.UPDATES_BUSY, color = quiet)
        is InstallStep.Downloading, InstallStep.Verifying -> {
            val loading = step as? InstallStep.Downloading
            val isKnown = loading != null && loading.total > 0
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (loading != null) SettingsStrings.UPDATES_DOWNLOADING else SettingsStrings.UPDATES_VERIFYING, Modifier.weight(1f))
                if (loading != null && isKnown) {
                    fun size(bytes: Long) = SizeFormatter.format(bytes, SizeFormat.AUTO)
                    Text("${size(loading.done)} / ${size(loading.total)}", color = quiet)
                }
            }
            if (loading != null && isKnown) {
                val part by animateFloatAsState((loading.done.toFloat() / loading.total).coerceIn(0f, 1f), Motion.calm())
                LinearWavyProgressIndicator(progress = { part.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            } else {
                LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            }
        }
        InstallStep.NeedsPermission -> Text(SettingsStrings.UPDATES_PERMISSION)
        InstallStep.Confirming -> Text(SettingsStrings.UPDATES_CONFIRMING)
        InstallStep.Restarting -> Text(SettingsStrings.UPDATES_RESTARTING)
        is InstallStep.ByHand -> {
            Text(SettingsStrings.UPDATES_BY_HAND)
            SelectionContainer {
                Text(
                    text = step.command,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(LocalUi.current.shapes.card)
                        .background(MaterialTheme.colorScheme.surfaceBright)
                        .padding(14.dp),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                )
            }
        }
        is InstallStep.Failed -> Text(
            text = when (step.reason) {
                InstallFailure.DOWNLOAD -> SettingsStrings.UPDATES_NOT_DOWNLOADED
                InstallFailure.UNTRUSTED -> SettingsStrings.UPDATES_UNTRUSTED
                InstallFailure.REPLACE -> SettingsStrings.UPDATES_NOT_REPLACED
            },
            color = MaterialTheme.colorScheme.error,
        )
    }
}

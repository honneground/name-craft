package com.namecraft.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.namecraft.APP_VERSION
import com.namecraft.engine.UpdateFailure
import com.namecraft.engine.UpdateStatus
import com.namecraft.i18n.SettingsStrings
import com.namecraft.platform.reloadApp

/** What the last check has found, with the button for the next step. */
@Composable
internal fun UpdateSegment(status: UpdateStatus, isWeb: Boolean, onCheck: () -> Unit, onShow: () -> Unit) {
    Segment(Modifier) {
        val (title, hint) = when (status) {
            UpdateStatus.NotChecked, UpdateStatus.Checking ->
                SettingsStrings.UPDATES to if (isWeb) SettingsStrings.UPDATES_HINT_WEB else SettingsStrings.UPDATES_HINT
            UpdateStatus.UpToDate -> SettingsStrings.UPDATES_NONE to null
            UpdateStatus.NothingPublished -> SettingsStrings.UPDATES_UNPUBLISHED to null
            is UpdateStatus.Available -> SettingsStrings.updateAvailable(status.version) to null
            is UpdateStatus.Failed -> SettingsStrings.UPDATES_FAILED to when (status.reason) {
                UpdateFailure.UNREACHABLE -> SettingsStrings.UPDATES_UNREACHABLE
                UpdateFailure.TOO_MANY_REQUESTS -> SettingsStrings.UPDATES_TOO_MANY
                UpdateFailure.UNREADABLE -> SettingsStrings.UPDATES_UNREADABLE
            }
        }
        SettingLabel(title, hint, Modifier.weight(1f))
        when (status) {
            is UpdateStatus.Available -> AppButton(SettingsStrings.UPDATES_SHOW, onShow, kind = ButtonKind.PRIMARY)
            UpdateStatus.Checking -> AppButton(SettingsStrings.UPDATES_CHECKING, {}, enabled = false)
            UpdateStatus.NotChecked -> AppButton(SettingsStrings.UPDATES_CHECK, onCheck)
            else -> AppButton(SettingsStrings.UPDATES_AGAIN, onCheck)
        }
    }
}

@Composable
fun UpdateDialog(update: UpdateStatus.Available, canReload: Boolean, onDismiss: () -> Unit) {
    val browser = LocalUriHandler.current
    val url = update.url
    AppDialog(
        onDismissRequest = onDismiss,
        title = SettingsStrings.updateAvailable(update.version),
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (url == null) SettingsStrings.updateByReload(APP_VERSION) else SettingsStrings.updateByDownload(APP_VERSION))
                if (update.notes.isNotEmpty()) {
                    Text(update.notes, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        dismissButton = { AppButton(SettingsStrings.UPDATES_LATER, onDismiss) },
        confirmButton = {
            if (url == null) AppButton(SettingsStrings.UPDATES_RELOAD, ::reloadApp, kind = ButtonKind.PRIMARY, enabled = canReload)
            else AppButton(SettingsStrings.UPDATES_DOWNLOAD, {
                runCatching { browser.openUri(url) }
                onDismiss()
            }, kind = ButtonKind.PRIMARY)
        },
    )
}

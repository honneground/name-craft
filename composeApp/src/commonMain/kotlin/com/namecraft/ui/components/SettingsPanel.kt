package com.namecraft.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import com.namecraft.APP_VERSION
import com.namecraft.engine.UpdateStatus
import com.namecraft.i18n.LocalAppStrings
import com.namecraft.i18n.SettingsStrings
import com.namecraft.model.AppSettings
import com.namecraft.model.CopySuffixStyle
import com.namecraft.model.SortKey
import com.namecraft.model.TakenNamePolicy
import com.namecraft.platform.FolderMenu
import com.namecraft.platform.PlatformInfo
import com.namecraft.platform.PlatformKind
import com.namecraft.ui.theme.LocalUi
import kotlinx.coroutines.launch

enum class SettingsTab(val title: String) {
    RENAMING(SettingsStrings.RENAMING),
    ORDER(SettingsStrings.ORDER),
    ADVANCED(SettingsStrings.ADVANCED),
    GENERAL(SettingsStrings.GENERAL),
}

/** What the app does. How it looks is up to the [AppearancePanel]. */
@Composable
fun SettingsPanel(
    settings: AppSettings,
    platform: PlatformInfo,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit,
    updateStatus: UpdateStatus,
    onCheckForUpdates: () -> Unit,
    onShowUpdate: () -> Unit,
    onOpenSamples: () -> Unit,
    modifier: Modifier = Modifier,
    initialTab: SettingsTab = SettingsTab.RENAMING,
) {
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    OptionPages(LocalAppStrings.current.settings, SettingsTab.entries, tab, { tab = it }, { it.title }, onClose, modifier) { page ->
        when (page) {
            SettingsTab.RENAMING -> RenamingPage(settings, onChange)
            SettingsTab.ORDER -> OrderPage(settings, onChange)
            SettingsTab.GENERAL -> GeneralPage(settings, platform, onChange, onReset) {
                UpdateSegment(updateStatus, platform.kind == PlatformKind.WEB, onCheckForUpdates, onShowUpdate)
            }
            SettingsTab.ADVANCED -> AdvancedPage(settings, platform, onChange, onOpenSamples)
        }
    }
}

@Composable
private fun RenamingPage(settings: AppSettings, onChange: ((AppSettings) -> AppSettings) -> Unit) {
    SettingsGroup(null) {
        ChoiceSetting(SettingsStrings.TAKEN, SettingsStrings.TAKEN_HINT, TakenNamePolicy.entries, settings.takenNames, {
            when (it) {
                TakenNamePolicy.BLOCK -> "Stop and show it"
                TakenNamePolicy.ADD_NUMBER -> "Add a number"
            }
        }) { v -> onChange { it.copy(takenNames = v) } }
        if (settings.takenNames == TakenNamePolicy.ADD_NUMBER) {
            ChoiceSetting(SettingsStrings.SUFFIX, null, CopySuffixStyle.entries, settings.copySuffix, {
                "photo${it.sample}"
            }) { v -> onChange { it.copy(copySuffix = v) } }
        }
        SwitchSetting(SettingsStrings.CONTINUE_NUMBERS, SettingsStrings.CONTINUE_NUMBERS_HINT, settings.continueNumbering) { v ->
            onChange { it.copy(continueNumbering = v) }
        }
        SwitchSetting(SettingsStrings.MATCHING, SettingsStrings.MATCHING_HINT, settings.keepMatching) { v ->
            onChange { it.copy(keepMatching = v) }
        }
        SwitchSetting(SettingsStrings.CONFIRM, null, settings.confirmRename) { v -> onChange { it.copy(confirmRename = v) } }
        SwitchSetting(SettingsStrings.RESULT, SettingsStrings.RESULT_HINT, settings.showResultMessage) { v ->
            onChange { it.copy(showResultMessage = v) }
        }
        ChoiceSetting(SettingsStrings.UNDO_LIMIT, SettingsStrings.UNDO_LIMIT_HINT, AppSettings.UNDO_LIMITS, settings.undoLimit, {
            "$it"
        }) { v -> onChange { it.copy(undoLimit = v) } }
    }
}

@Composable
private fun OrderPage(settings: AppSettings, onChange: ((AppSettings) -> AppSettings) -> Unit) {
    SettingsGroup(null) {
        ChipSetting(SettingsStrings.SORT, SettingsStrings.SORT_HINT, SortKey.entries, settings.sortKey, {
            when (it) {
                SortKey.NAME -> "Name"
                SortKey.MODIFIED -> "Modified"
                SortKey.CREATED -> "Created"
                SortKey.TAKEN -> "Date taken"
                SortKey.SIZE -> "Size"
                SortKey.TYPE -> "Type"
            }
        }) { v -> onChange { it.copy(sortKey = v) } }
        ChoiceSetting(SettingsStrings.SORT_ORDER, null, listOf(false, true), settings.sortDescending, {
            if (it) "Descending" else "Ascending"
        }) { v -> onChange { it.copy(sortDescending = v) } }
        SwitchSetting(SettingsStrings.NATURAL, SettingsStrings.NATURAL_HINT, settings.naturalSort) { v ->
            onChange { it.copy(naturalSort = v) }
        }
        SwitchSetting(SettingsStrings.FOLDERS_FIRST, null, settings.foldersFirst) { v -> onChange { it.copy(foldersFirst = v) } }
        SwitchSetting(SettingsStrings.GROUP_CHANGED, SettingsStrings.GROUP_CHANGED_HINT, settings.groupChanged) { v ->
            onChange { it.copy(groupChanged = v) }
        }
    }
}

@Composable
private fun AdvancedPage(
    settings: AppSettings,
    platform: PlatformInfo,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
    onOpenSamples: () -> Unit,
) {
    if (platform.canChangeFiles || platform.canTransfer) BeyondNames(settings, platform, onChange)
    SettingsGroup(SettingsStrings.SAMPLES) {
        Segment(Modifier) {
            SettingLabel(SettingsStrings.SAMPLES_TITLE, SettingsStrings.SAMPLES_HINT, Modifier.weight(1f))
            AppButton(SettingsStrings.SAMPLES_OPEN, onOpenSamples)
        }
    }
}

@Composable
private fun BeyondNames(settings: AppSettings, platform: PlatformInfo, onChange: ((AppSettings) -> AppSettings) -> Unit) {
    SettingsGroup(null) {
        if (platform.canChangeFiles) {
            SwitchSetting(SettingsStrings.FILE_CHANGES, SettingsStrings.FILE_CHANGES_HINT, settings.allowFileChanges) { v ->
                onChange { it.copy(allowFileChanges = v) }
            }
        }
        if (platform.canTransfer) {
            SwitchSetting(SettingsStrings.TRANSFER, SettingsStrings.TRANSFER_HINT, settings.allowTransfer) { v ->
                onChange { it.copy(allowTransfer = v) }
            }
        }
    }
    HintText(SettingsStrings.ADVANCED_NOTE, Modifier.padding(horizontal = LocalUi.current.inset))
}

@Composable
private fun GeneralPage(
    settings: AppSettings,
    platform: PlatformInfo,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
    onReset: () -> Unit,
    updates: @Composable () -> Unit,
) {
    SettingsGroup(SettingsStrings.STARTUP) {
        if (!platform.forgetsFiles) {
            SwitchSetting(SettingsStrings.REOPEN, null, settings.reopenLastFolder) { v -> onChange { it.copy(reopenLastFolder = v) } }
        }
        SwitchSetting(SettingsStrings.RESTORE_RULES, null, settings.restoreRules) { v -> onChange { it.copy(restoreRules = v) } }
        if (platform.kind == PlatformKind.DESKTOP) {
            SwitchSetting(SettingsStrings.REMEMBER_WINDOW, null, settings.rememberWindow) { v ->
                onChange { it.copy(rememberWindow = v) }
            }
            platform.folderMenu?.let { FolderMenuSetting(it) }
            SwitchSetting(SettingsStrings.ON_TOP, null, settings.alwaysOnTop) { v -> onChange { it.copy(alwaysOnTop = v) } }
        }
    }
    if (platform.kind == PlatformKind.DESKTOP) {
        SettingsGroup(SettingsStrings.SHORTCUTS) { Shortcuts(isMac = "Mac" in platform.name) }
    }
    SettingsGroup(SettingsStrings.ABOUT) {
        Segment(Modifier, Arrangement.SpaceBetween) {
            Text(SettingsStrings.VERSION, style = MaterialTheme.typography.bodyMedium)
            Text(APP_VERSION, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val browser = LocalUriHandler.current
        Segment(Modifier) {
            SettingLabel(SettingsStrings.LICENSE, SettingsStrings.LICENSE_HINT, Modifier.weight(1f))
            AppButton(SettingsStrings.SOURCE, { runCatching { browser.openUri(SettingsStrings.SOURCE_URL) } })
        }
        updates()
        SwitchSetting(SettingsStrings.UPDATES_AT_START, SettingsStrings.UPDATES_AT_START_HINT, settings.checkForUpdates) { v ->
            onChange { it.copy(checkForUpdates = v) }
        }
    }
    RestoreDefaults(SettingsStrings.RESET_TITLE, SettingsStrings.RESET_BODY, onReset)
}

@Composable
private fun FolderMenuSetting(menu: FolderMenu) {
    var enabled by remember(menu) { mutableStateOf<Boolean?>(null) }
    var error by remember(menu) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    suspend fun refresh(change: Boolean? = null) {
        enabled = null
        error = false
        if (change != null) runCatching { menu.setEnabled(change) }.onFailure { error = true }
        enabled = runCatching { menu.enabled() }.onFailure { error = true }.getOrNull()
        if (change != null && change != enabled) error = true
    }
    LaunchedEffect(menu) { refresh() }
    val value = enabled
    val hint = if (error) SettingsStrings.MENU_FAILURE else SettingsStrings.MENU_HINT
    if (value == null) {
        Segment(Modifier) { SettingLabel(SettingsStrings.MENU, hint, Modifier.weight(1f)) }
    } else {
        SwitchSetting(SettingsStrings.MENU, hint, value) { scope.launch { refresh(it) } }
    }
}

@Composable
private fun Shortcuts(isMac: Boolean) {
    val shortcuts = listOf(
        "Open folder" to "Ctrl+O",
        "Rename" to "Ctrl+Enter",
        "Undo the last rename" to "Ctrl+Shift+Z",
        "Settings" to "Ctrl+,",
        "Larger, smaller interface" to "Ctrl+=  Ctrl+-",
        "Normal interface size" to "Ctrl+0",
    )
    for ((action, keys) in shortcuts) {
        Segment(Modifier, Arrangement.SpaceBetween) {
            Text(action, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = if (isMac) keys.replace("Ctrl", "⌘") else keys,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

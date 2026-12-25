package com.namecraft.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.namecraft.engine.DiffAlgorithm
import com.namecraft.i18n.LocalAppStrings
import com.namecraft.i18n.SettingsStrings
import com.namecraft.model.AppSettings
import com.namecraft.model.ChangeHighlight
import com.namecraft.model.ChangePalette
import com.namecraft.model.CopySuffixStyle
import com.namecraft.model.DateStyle
import com.namecraft.model.FileItem
import com.namecraft.model.PreviewItem
import com.namecraft.model.SizeFormat
import com.namecraft.model.SortKey
import com.namecraft.model.TakenNamePolicy
import com.namecraft.platform.PlatformInfo
import com.namecraft.platform.PlatformKind
import com.namecraft.ui.theme.LocalUi
import com.namecraft.ui.theme.diffColorsFor
import com.namecraft.ui.theme.isDarkTheme

enum class SettingsPage(val title: String) {
    APPEARANCE(SettingsStrings.APPEARANCE),
    FILE_LIST(SettingsStrings.FILE_LIST),
    RENAMING(SettingsStrings.RENAMING),
    GENERAL(SettingsStrings.GENERAL),
}

/**
 * Sits where the rules are, so the real file list stays in view and shows every change at once.
 * There is nothing to confirm or to lose.
 */
@Composable
fun SettingsPanel(
    settings: AppSettings,
    platform: PlatformInfo,
    systemColors: SystemColors?,
    /** Shows a few sample rows when the file list is not visible or empty. */
    showExample: Boolean,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    initialPage: SettingsPage = SettingsPage.APPEARANCE,
) {
    val ui = LocalUi.current
    var page by rememberSaveable { mutableStateOf(initialPage) }
    var confirmingReset by remember { mutableStateOf(false) }

    Column(modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = ui.edge, end = ui.gap, top = ui.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(LocalAppStrings.current.settings, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            IconAction(Icons.Rounded.Close, LocalAppStrings.current.close, onClose)
        }
        Segmented(
            options = SettingsPage.entries,
            selected = page,
            onSelect = { page = it },
            labelOf = { it.title },
            modifier = Modifier.fillMaxWidth().padding(horizontal = ui.edge, vertical = ui.gap),
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(remember(page) { ScrollState(0) })
                .padding(horizontal = ui.edge, vertical = ui.gap),
            verticalArrangement = Arrangement.spacedBy(ui.section),
        ) {
            when (page) {
                SettingsPage.APPEARANCE -> AppearancePage(settings, systemColors, onChange)
                SettingsPage.FILE_LIST -> FileListPage(settings, platform, showExample, onChange)
                SettingsPage.RENAMING -> RenamingPage(settings, onChange)
                SettingsPage.GENERAL -> GeneralPage(settings, platform, onChange) { confirmingReset = true }
            }
        }
    }
    if (confirmingReset) {
        ConfirmDialog(
            title = SettingsStrings.RESET_TITLE,
            body = SettingsStrings.RESET_BODY,
            confirmLabel = SettingsStrings.RESET,
            onConfirm = {
                confirmingReset = false
                onReset()
            },
            onDismiss = { confirmingReset = false },
        )
    }
}

@Composable
private fun FileListPage(
    settings: AppSettings,
    platform: PlatformInfo,
    showExample: Boolean,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
) {
    if (showExample) ListExample(settings)
    Section(SettingsStrings.CHANGES) {
        ChoiceSetting(SettingsStrings.HIGHLIGHT, null, ChangeHighlight.entries, settings.changeHighlight, {
            when (it) {
                ChangeHighlight.FILLED -> "Background"
                ChangeHighlight.TEXT -> "Text color"
                ChangeHighlight.OFF -> "Off"
            }
        }) { v -> onChange { it.copy(changeHighlight = v) } }
        if (settings.changeHighlight != ChangeHighlight.OFF) ChangeColorCards(settings, onChange)
    }
    Section(SettingsStrings.ROWS)
    // The browser build ships a single font.
    if (platform.kind != PlatformKind.WEB) {
        SwitchSetting(SettingsStrings.MONOSPACE, SettingsStrings.MONOSPACE_HINT, settings.monospacedNames) { v ->
            onChange { it.copy(monospacedNames = v) }
        }
    }
    SwitchSetting(SettingsStrings.ICONS, null, settings.showIcons) { v -> onChange { it.copy(showIcons = v) } }
    SwitchSetting(SettingsStrings.GRID, null, settings.showGridLines) { v -> onChange { it.copy(showGridLines = v) } }
    SwitchSetting(SettingsStrings.STRIPES, null, settings.stripedRows) { v -> onChange { it.copy(stripedRows = v) } }
    SwitchSetting(SettingsStrings.SIZE_COLUMN, SettingsStrings.COLUMNS_HINT, settings.showSize) { v ->
        onChange { it.copy(showSize = v) }
    }
    SwitchSetting(SettingsStrings.DATE_COLUMN, SettingsStrings.COLUMNS_HINT, settings.showModified) { v ->
        onChange { it.copy(showModified = v) }
    }
    if (settings.showSize) {
        ChoiceSetting(SettingsStrings.SIZE_FORMAT, null, SizeFormat.entries, settings.sizeFormat, {
            when (it) {
                SizeFormat.AUTO -> "Automatic"
                SizeFormat.KILOBYTES -> "KB"
                SizeFormat.BYTES -> "Bytes"
            }
        }) { v -> onChange { it.copy(sizeFormat = v) } }
    }
    if (settings.showModified) {
        ChoiceSetting(SettingsStrings.DATE_FORMAT, null, DateStyle.entries, settings.dateStyle, {
            when (it) {
                DateStyle.ISO -> "2026-12-31"
                DateStyle.DAY_FIRST -> "31/12/2026"
                DateStyle.MONTH_FIRST -> "12/31/2026"
            }
        }) { v -> onChange { it.copy(dateStyle = v) } }
    }
    Section(SettingsStrings.ORDER)
    ChoiceSetting(SettingsStrings.SORT, SettingsStrings.SORT_HINT, SortKey.entries, settings.sortKey, {
        when (it) {
            SortKey.NAME -> "Name"
            SortKey.MODIFIED -> "Modified"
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

@Composable
private fun RenamingPage(settings: AppSettings, onChange: ((AppSettings) -> AppSettings) -> Unit) {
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
    SwitchSetting(SettingsStrings.CONFIRM, null, settings.confirmRename) { v -> onChange { it.copy(confirmRename = v) } }
    SwitchSetting(SettingsStrings.RESULT, SettingsStrings.RESULT_HINT, settings.showResultMessage) { v ->
        onChange { it.copy(showResultMessage = v) }
    }
    ChoiceSetting(SettingsStrings.UNDO_LIMIT, SettingsStrings.UNDO_LIMIT_HINT, AppSettings.UNDO_LIMITS, settings.undoLimit, {
        "$it"
    }) { v -> onChange { it.copy(undoLimit = v) } }
}

@Composable
private fun GeneralPage(
    settings: AppSettings,
    platform: PlatformInfo,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
    onReset: () -> Unit,
) {
    Section(SettingsStrings.STARTUP)
    if (!platform.isDemoSandbox) {
        SwitchSetting(SettingsStrings.REOPEN, null, settings.reopenLastFolder) { v -> onChange { it.copy(reopenLastFolder = v) } }
    }
    SwitchSetting(SettingsStrings.RESTORE_RULES, null, settings.restoreRules) { v -> onChange { it.copy(restoreRules = v) } }
    if (platform.kind == PlatformKind.DESKTOP) {
        SwitchSetting(SettingsStrings.REMEMBER_WINDOW, null, settings.rememberWindow) { v ->
            onChange { it.copy(rememberWindow = v) }
        }
        SwitchSetting(SettingsStrings.ON_TOP, null, settings.alwaysOnTop) { v -> onChange { it.copy(alwaysOnTop = v) } }
        Section(SettingsStrings.SHORTCUTS) { Shortcuts(isMac = "Mac" in platform.name) }
    }
    AppButton(SettingsStrings.RESET, onReset)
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
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(action, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = if (isMac) keys.replace("Ctrl", "⌘") else keys,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ChangeColorCards(settings: AppSettings, onChange: ((AppSettings) -> AppSettings) -> Unit) {
    val dark = isDarkTheme(settings)
    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (palette in ChangePalette.entries) {
            val colors = remember(settings, dark) { diffColorsFor(settings.copy(changePalette = palette), dark) }
            val label = when (palette) {
                ChangePalette.GREEN_RED -> "Green, red"
                ChangePalette.BLUE_ORANGE -> "Color-blind safe"
                ChangePalette.ACCENT -> "Theme color"
            }
            Card(label, settings.changePalette == palette, { onChange { it.copy(changePalette = palette) } }, Modifier.weight(1f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .padding(vertical = 11.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                ) {
                    val style = MaterialTheme.typography.bodyMedium
                    Text("old", Modifier.background(colors.removedBg), colors.removedFg, style = style, textDecoration = TextDecoration.LineThrough)
                    Text("new", Modifier.background(colors.addedBg), colors.addedFg, style = style)
                }
            }
        }
    }
}

@Composable
private fun ListExample(settings: AppSettings) {
    val rows = remember {
        fun row(old: String, new: String): PreviewItem {
            val diff = DiffAlgorithm.diff(old, new)
            return PreviewItem(FileItem(old, old, "/"), new, old != new, diff.oldSegments, diff.newSegments, emptyList())
        }
        listOf(row("IMG_1015.jpg", "Trip_1015.jpg"), row("Notes  draft.txt", "Notes.txt"), row("report.pdf", "report.pdf"))
    }
    val ui = LocalUi.current
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.clip(ui.corner).background(colors.surfaceContainerLowest).border(1.dp, colors.outlineVariant, ui.corner),
    ) {
        rows.forEachIndexed { i, entry ->
            if (i > 0 && settings.showGridLines) HorizontalDivider(color = colors.outlineVariant)
            PreviewRow(entry, settings, VisibleColumns(size = false, modified = false), isWide = false, isOdd = i % 2 == 1, showPath = false)
        }
    }
}

@Composable
private fun SettingLabel(title: String, hint: String?, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium)
        if (hint != null) {
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun <T> ChoiceSetting(
    title: String,
    hint: String?,
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    SettingLabel(title, hint)
    Segmented(options, selected, onSelect, labelOf, Modifier.fillMaxWidth())
}

@Composable
internal fun SwitchSetting(title: String, hint: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SettingLabel(title, hint, Modifier.weight(1f))
        AppSwitch(checked, null, title)
    }
}

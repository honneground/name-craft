package com.namecraft.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.namecraft.engine.DiffAlgorithm
import com.namecraft.i18n.LocalAppStrings
import com.namecraft.i18n.SettingsStrings
import com.namecraft.model.AppSettings
import com.namecraft.model.ChangeHighlight
import com.namecraft.model.ChangePalette
import com.namecraft.model.CopySuffixStyle
import com.namecraft.model.CornerStyle
import com.namecraft.model.DarkStyle
import com.namecraft.model.DateStyle
import com.namecraft.model.FileItem
import com.namecraft.model.PreviewItem
import com.namecraft.model.SizeFormat
import com.namecraft.model.SortKey
import com.namecraft.model.SurfaceTint
import com.namecraft.model.TakenNamePolicy
import com.namecraft.model.ThemeMode
import com.namecraft.model.UiDensity
import com.namecraft.platform.PlatformInfo
import com.namecraft.platform.PlatformKind
import com.namecraft.ui.theme.LocalUi

enum class SettingsPage(val title: String) {
    APPEARANCE(SettingsStrings.APPEARANCE),
    FILE_LIST(SettingsStrings.FILE_LIST),
    RENAMING(SettingsStrings.RENAMING),
    STARTUP(SettingsStrings.STARTUP),
    SHORTCUTS(SettingsStrings.SHORTCUTS),
}

private val AccentPresets = listOf(
    "Blue" to 0x2457F0,
    "Teal" to 0x0F766E,
    "Green" to 0x2F7D32,
    "Amber" to 0xB45309,
    "Red" to 0xC62828,
    "Pink" to 0xBE185D,
    "Violet" to 0x6D28D9,
    "Graphite" to 0x52525B,
)

/** Every change applies at once, so there is nothing to confirm or to lose. */
@Composable
fun SettingsDialog(
    settings: AppSettings,
    platform: PlatformInfo,
    systemColorsAvailable: Boolean,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
    initialPage: SettingsPage = SettingsPage.APPEARANCE,
) {
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme
    var page by remember { mutableStateOf(initialPage) }
    var confirmingReset by remember { mutableStateOf(false) }
    val pages = SettingsPage.entries.filter { it != SettingsPage.SHORTCUTS || platform.kind == PlatformKind.DESKTOP }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        CompositionLocalProvider(LocalDensity provides density) {
            BoxWithConstraints(contentAlignment = Alignment.Center) {
                val isWide = maxWidth >= 720.dp
                val shape = LocalUi.current.cornerLarge
                Column(
                    modifier = Modifier
                        .padding(if (isWide) 24.dp else 0.dp)
                        .then(if (isWide) Modifier.widthIn(max = 840.dp).heightIn(max = 640.dp) else Modifier)
                        .fillMaxSize()
                        .then(if (isWide) Modifier.clip(shape) else Modifier)
                        .background(colors.surfaceContainerLowest)
                        .then(if (isWide) Modifier.border(1.dp, colors.outlineVariant, shape) else Modifier),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(LocalAppStrings.current.settings, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                        IconAction(Icons.Rounded.Close, LocalAppStrings.current.close, onDismiss)
                    }
                    HorizontalDivider(color = colors.outlineVariant)
                    val content: @Composable (SettingsPage) -> Unit = {
                        PageContent(it, settings, platform, systemColorsAvailable, isWide, onChange)
                    }
                    if (isWide) {
                        Row(Modifier.weight(1f)) {
                            Column(
                                modifier = Modifier.width(196.dp).fillMaxHeight().background(colors.surfaceContainerLow).padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                for (entry in pages) NavItem(entry.title, entry == page) { page = entry }
                                Spacer(Modifier.weight(1f))
                                AppButton(SettingsStrings.RESET, { confirmingReset = true }, kind = ButtonKind.PLAIN)
                            }
                            VerticalDivider(color = colors.outlineVariant)
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .verticalScroll(remember(page) { ScrollState(0) })
                                    .padding(horizontal = 24.dp, vertical = 12.dp),
                            ) { content(page) }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = 8.dp),
                        ) {
                            for (entry in pages) {
                                Text(
                                    text = entry.title,
                                    modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.primary,
                                )
                                content(entry)
                            }
                            AppButton(
                                text = SettingsStrings.RESET,
                                onClick = { confirmingReset = true },
                                modifier = Modifier.padding(vertical = 20.dp),
                            )
                        }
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
    }
}

@Composable
private fun NavItem(label: String, selected: Boolean, onClick: () -> Unit) {
    val ui = LocalUi.current
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(ui.control)
            .clip(ui.corner)
            .background(if (selected) colors.primaryContainer else Color.Transparent)
            .selectable(selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) colors.onPrimaryContainer else colors.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
private fun PageContent(
    page: SettingsPage,
    settings: AppSettings,
    platform: PlatformInfo,
    systemColorsAvailable: Boolean,
    isWide: Boolean,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
) {
    when (page) {
        SettingsPage.APPEARANCE -> AppearancePage(settings, systemColorsAvailable, isWide, onChange)
        SettingsPage.FILE_LIST -> FileListPage(settings, platform, isWide, onChange)
        SettingsPage.RENAMING -> RenamingPage(settings, isWide, onChange)
        SettingsPage.STARTUP -> StartupPage(settings, platform, onChange)
        SettingsPage.SHORTCUTS -> ShortcutsPage(isMac = "Mac" in platform.name)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearancePage(
    settings: AppSettings,
    systemColorsAvailable: Boolean,
    isWide: Boolean,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
) {
    ChoiceSetting(SettingsStrings.THEME, null, isWide, ThemeMode.entries, settings.themeMode, {
        when (it) {
            ThemeMode.SYSTEM -> "System"
            ThemeMode.LIGHT -> "Light"
            ThemeMode.DARK -> "Dark"
        }
    }) { v -> onChange { it.copy(themeMode = v) } }
    if (settings.themeMode != ThemeMode.LIGHT) {
        ChoiceSetting(SettingsStrings.DARK_STYLE, SettingsStrings.DARK_STYLE_HINT, isWide, DarkStyle.entries, settings.darkStyle, {
            when (it) {
                DarkStyle.DIM -> "Dim"
                DarkStyle.DARK -> "Dark"
                DarkStyle.BLACK -> "Black"
            }
        }) { v -> onChange { it.copy(darkStyle = v) } }
    }
    if (systemColorsAvailable) {
        SwitchSetting(SettingsStrings.SYSTEM_COLORS, SettingsStrings.SYSTEM_COLORS_HINT, settings.useSystemColors) { v ->
            onChange { it.copy(useSystemColors = v) }
        }
    }
    // The system supplies a complete scheme, so these would have no effect on it.
    if (!systemColorsAvailable || !settings.useSystemColors) {
        Setting(SettingsStrings.ACCENT, null, isWide) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                for ((name, rgb) in AccentPresets) {
                    Swatch(name, rgb, settings.accent == rgb) { onChange { it.copy(accent = rgb) } }
                }
                HexField(settings.accent, Modifier.padding(start = 6.dp)) { rgb -> onChange { it.copy(accent = rgb) } }
            }
        }
        ChoiceSetting(SettingsStrings.TINT, SettingsStrings.TINT_HINT, isWide, SurfaceTint.entries, settings.surfaceTint, {
            when (it) {
                SurfaceTint.NEUTRAL -> "None"
                SurfaceTint.SUBTLE -> "Subtle"
                SurfaceTint.STRONG -> "Strong"
            }
        }) { v -> onChange { it.copy(surfaceTint = v) } }
        SwitchSetting(SettingsStrings.CONTRAST, SettingsStrings.CONTRAST_HINT, settings.highContrast) { v ->
            onChange { it.copy(highContrast = v) }
        }
    }
    ChoiceSetting(SettingsStrings.CORNERS, null, isWide, CornerStyle.entries, settings.corners, {
        when (it) {
            CornerStyle.SQUARE -> "Square"
            CornerStyle.ROUNDED -> "Rounded"
            CornerStyle.ROUND -> "Round"
        }
    }) { v -> onChange { it.copy(corners = v) } }
    ChoiceSetting(SettingsStrings.DENSITY, null, isWide, UiDensity.entries, settings.density, {
        when (it) {
            UiDensity.COMPACT -> "Compact"
            UiDensity.COMFORTABLE -> "Normal"
            UiDensity.SPACIOUS -> "Spacious"
        }
    }) { v -> onChange { it.copy(density = v) } }
    ChoiceSetting(SettingsStrings.ZOOM, null, isWide, AppSettings.ZOOM_STEPS, settings.zoomPercent, { "$it%" }) { v ->
        onChange { it.copy(zoomPercent = v) }
    }
}

@Composable
private fun FileListPage(
    settings: AppSettings,
    platform: PlatformInfo,
    isWide: Boolean,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
) {
    ListExample(settings, isWide)
    ChoiceSetting(SettingsStrings.HIGHLIGHT, null, isWide, ChangeHighlight.entries, settings.changeHighlight, {
        when (it) {
            ChangeHighlight.FILLED -> "Background"
            ChangeHighlight.TEXT -> "Text color"
            ChangeHighlight.OFF -> "Off"
        }
    }) { v -> onChange { it.copy(changeHighlight = v) } }
    if (settings.changeHighlight != ChangeHighlight.OFF) {
        ChoiceSetting(SettingsStrings.PALETTE, SettingsStrings.PALETTE_HINT, isWide, ChangePalette.entries, settings.changePalette, {
            when (it) {
                ChangePalette.GREEN_RED -> "Green, red"
                ChangePalette.BLUE_ORANGE -> "Blue, orange"
                ChangePalette.ACCENT -> "Accent"
            }
        }) { v -> onChange { it.copy(changePalette = v) } }
    }
    // The browser build ships a single font.
    if (platform.kind != PlatformKind.WEB) {
        SwitchSetting(SettingsStrings.MONOSPACE, SettingsStrings.MONOSPACE_HINT, settings.monospacedNames) { v ->
            onChange { it.copy(monospacedNames = v) }
        }
    }
    SwitchSetting(SettingsStrings.ICONS, null, settings.showIcons) { v -> onChange { it.copy(showIcons = v) } }
    SwitchSetting(SettingsStrings.GRID, null, settings.showGridLines) { v -> onChange { it.copy(showGridLines = v) } }
    SwitchSetting(SettingsStrings.STRIPES, null, settings.stripedRows) { v -> onChange { it.copy(stripedRows = v) } }
    Setting(SettingsStrings.COLUMNS, SettingsStrings.COLUMNS_HINT, isWide) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CheckOption("Size", settings.showSize, { v -> onChange { it.copy(showSize = v) } })
            CheckOption("Modified", settings.showModified, { v -> onChange { it.copy(showModified = v) } })
        }
    }
    if (settings.showSize) {
        ChoiceSetting(SettingsStrings.SIZE_FORMAT, null, isWide, SizeFormat.entries, settings.sizeFormat, {
            when (it) {
                SizeFormat.AUTO -> "Automatic"
                SizeFormat.KILOBYTES -> "KB"
                SizeFormat.BYTES -> "Bytes"
            }
        }) { v -> onChange { it.copy(sizeFormat = v) } }
    }
    if (settings.showModified) {
        ChoiceSetting(SettingsStrings.DATE_FORMAT, null, isWide, DateStyle.entries, settings.dateStyle, {
            when (it) {
                DateStyle.ISO -> "2026-12-31"
                DateStyle.DAY_FIRST -> "31/12/2026"
                DateStyle.MONTH_FIRST -> "12/31/2026"
            }
        }) { v -> onChange { it.copy(dateStyle = v) } }
    }
    ChoiceSetting(SettingsStrings.SORT, SettingsStrings.SORT_HINT, isWide, SortKey.entries, settings.sortKey, {
        when (it) {
            SortKey.NAME -> "Name"
            SortKey.MODIFIED -> "Modified"
            SortKey.SIZE -> "Size"
            SortKey.TYPE -> "Type"
        }
    }) { v -> onChange { it.copy(sortKey = v) } }
    ChoiceSetting(SettingsStrings.SORT_ORDER, null, isWide, listOf(false, true), settings.sortDescending, {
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
private fun RenamingPage(settings: AppSettings, isWide: Boolean, onChange: ((AppSettings) -> AppSettings) -> Unit) {
    ChoiceSetting(SettingsStrings.TAKEN, SettingsStrings.TAKEN_HINT, isWide, TakenNamePolicy.entries, settings.takenNames, {
        when (it) {
            TakenNamePolicy.BLOCK -> "Stop and show it"
            TakenNamePolicy.ADD_NUMBER -> "Add a number"
        }
    }) { v -> onChange { it.copy(takenNames = v) } }
    if (settings.takenNames == TakenNamePolicy.ADD_NUMBER) {
        ChoiceSetting(SettingsStrings.SUFFIX, null, isWide, CopySuffixStyle.entries, settings.copySuffix, {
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
    ChoiceSetting(SettingsStrings.UNDO_LIMIT, null, isWide, AppSettings.UNDO_LIMITS, settings.undoLimit, {
        if (isWide) SettingsStrings.batches(it) else "$it"
    }) { v -> onChange { it.copy(undoLimit = v) } }
}

@Composable
private fun StartupPage(settings: AppSettings, platform: PlatformInfo, onChange: ((AppSettings) -> AppSettings) -> Unit) {
    if (!platform.isDemoSandbox) {
        SwitchSetting(SettingsStrings.REOPEN, null, settings.reopenLastFolder) { v -> onChange { it.copy(reopenLastFolder = v) } }
    }
    SwitchSetting(SettingsStrings.RESTORE_RULES, null, settings.restoreRules) { v -> onChange { it.copy(restoreRules = v) } }
    if (platform.kind == PlatformKind.DESKTOP) {
        SwitchSetting(SettingsStrings.REMEMBER_WINDOW, null, settings.rememberWindow) { v ->
            onChange { it.copy(rememberWindow = v) }
        }
        SwitchSetting(SettingsStrings.ON_TOP, null, settings.alwaysOnTop) { v -> onChange { it.copy(alwaysOnTop = v) } }
    }
}

@Composable
private fun ShortcutsPage(isMac: Boolean) {
    val shortcuts = listOf(
        "Open folder" to "Ctrl+O",
        "Rename" to "Ctrl+Enter",
        "Undo the last rename" to "Ctrl+Shift+Z",
        "Settings" to "Ctrl+,",
        "Larger interface" to "Ctrl+=",
        "Smaller interface" to "Ctrl+-",
        "Normal interface size" to "Ctrl+0",
    )
    for ((action, keys) in shortcuts) {
        Setting(action, null, isWide = true) {
            Text(if (isMac) keys.replace("Ctrl", "⌘") else keys, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Shows the list options on real rows, since the dialog covers the actual list. */
@Composable
private fun ListExample(settings: AppSettings, isWide: Boolean) {
    val rows = remember {
        fun row(old: String, new: String, size: Long): PreviewItem {
            val diff = DiffAlgorithm.diff(old, new)
            return PreviewItem(FileItem(old, old, "/", sizeBytes = size, lastModifiedMillis = 1_783_160_100_000), new, old != new, diff.oldSegments, diff.newSegments, emptyList())
        }
        listOf(
            row("IMG_1015.jpg", "Trip_1015.jpg", 4_200_000),
            row("Notes  draft.txt", "Notes.txt", 12_400),
            row("report.pdf", "report.pdf", 240_000),
        )
    }
    val ui = LocalUi.current
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        FieldLabel(SettingsStrings.EXAMPLE)
        Column(Modifier.clip(ui.corner).border(1.dp, colors.outlineVariant, ui.corner)) {
            rows.forEachIndexed { i, entry ->
                if (i > 0 && settings.showGridLines) HorizontalDivider(color = colors.outlineVariant)
                PreviewRow(
                    entry = entry,
                    settings = settings,
                    columns = VisibleColumns(settings.showSize && isWide, settings.showModified && isWide),
                    isWide = isWide,
                    isOdd = i % 2 == 1,
                    showPath = false,
                )
            }
        }
    }
}

/** Label on the left, control on the right; stacked when there is no room side by side. */
@Composable
private fun Setting(title: String, hint: String?, isWide: Boolean, control: @Composable () -> Unit) {
    if (isWide) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp).heightIn(min = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            SettingLabel(title, hint, Modifier.weight(1f))
            Box(Modifier.widthIn(max = 330.dp)) { control() }
        }
    } else {
        Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingLabel(title, hint, Modifier)
            control()
        }
    }
}

@Composable
private fun SettingLabel(title: String, hint: String?, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (hint != null) {
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun <T> ChoiceSetting(
    title: String,
    hint: String?,
    isWide: Boolean,
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
) = Setting(title, hint, isWide) {
    Segmented(options, selected, onSelect, labelOf, Modifier.then(if (isWide) Modifier.width(330.dp) else Modifier.fillMaxWidth()))
}

@Composable
private fun SwitchSetting(title: String, hint: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        SettingLabel(title, hint, Modifier.weight(1f))
        AppSwitch(checked, null, title)
    }
}

@Composable
private fun Swatch(name: String, rgb: Int, selected: Boolean, onClick: () -> Unit) {
    WithTooltip(name) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .border(2.dp, if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
                .padding(4.dp)
                .clip(CircleShape)
                .background(Color(0xFF000000 or rgb.toLong()))
                .selectable(selected, role = Role.RadioButton, onClick = onClick)
                .semantics { contentDescription = name },
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Icon(Icons.Rounded.Check, null, Modifier.size(14.dp), tint = Color.White)
        }
    }
}

@Composable
private fun HexField(rgb: Int, modifier: Modifier, onChange: (Int) -> Unit) {
    fun hex(value: Int) = "#" + value.toString(16).uppercase().padStart(6, '0')
    var focused by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    AppTextField(
        value = if (focused) draft else hex(rgb),
        onValueChange = { input ->
            draft = "#" + input.filter { it.isDigit() || it.lowercaseChar() in 'a'..'f' }.take(6).uppercase()
            if (draft.length == 7) onChange(draft.drop(1).toInt(16))
        },
        modifier = modifier.width(84.dp).semantics { contentDescription = SettingsStrings.ACCENT_HEX },
        isError = focused && draft.length != 7,
        onFocusChange = {
            if (it && !focused) draft = hex(rgb)
            focused = it
        },
    )
}

package com.namecraft.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.namecraft.engine.DiffAlgorithm
import com.namecraft.i18n.SettingsStrings
import com.namecraft.model.AppSettings
import com.namecraft.model.ChangeHighlight
import com.namecraft.model.ChangePalette
import com.namecraft.model.DateStyle
import com.namecraft.model.FileItem
import com.namecraft.model.PreviewItem
import com.namecraft.model.SizeFormat
import com.namecraft.platform.PlatformInfo
import com.namecraft.platform.PlatformKind
import com.namecraft.ui.theme.LocalUi
import com.namecraft.ui.theme.diffColorsFor
import com.namecraft.ui.theme.isDarkTheme

enum class AppearanceTab(val title: String) {
    THEME(SettingsStrings.THEME),
    FILE_LIST(SettingsStrings.FILE_LIST),
}

/** How the app looks. What it does with the files is up to the [SettingsPanel]. */
@Composable
fun AppearancePanel(
    settings: AppSettings,
    platform: PlatformInfo,
    systemColors: SystemColors?,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    initialTab: AppearanceTab = AppearanceTab.THEME,
) {
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    OptionPages(SettingsStrings.APPEARANCE, AppearanceTab.entries, tab, { tab = it }, { it.title }, onClose, modifier) { page ->
        when (page) {
            AppearanceTab.THEME -> ThemePage(settings, systemColors, onChange)
            AppearanceTab.FILE_LIST -> FileListPage(settings, platform, onChange)
        }
        RestoreDefaults(SettingsStrings.RESET_LOOK_TITLE, SettingsStrings.RESET_LOOK_BODY, onReset)
    }
}

@Composable
private fun FileListPage(
    settings: AppSettings,
    platform: PlatformInfo,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
) {
    ListExample(settings)
    SettingsGroup(SettingsStrings.CHANGES) {
        ChoiceSetting(SettingsStrings.HIGHLIGHT, null, ChangeHighlight.entries, settings.changeHighlight, {
            when (it) {
                ChangeHighlight.FILLED -> "Background"
                ChangeHighlight.TEXT -> "Text color"
                ChangeHighlight.OFF -> "Off"
            }
        }) { v -> onChange { it.copy(changeHighlight = v) } }
        if (settings.changeHighlight != ChangeHighlight.OFF) ChangeColorCards(settings, onChange)
    }
    SettingsGroup(SettingsStrings.ROWS) {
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
    }
}

@Composable
private fun ChangeColorCards(settings: AppSettings, onChange: ((AppSettings) -> AppSettings) -> Unit) {
    val dark = isDarkTheme(settings)
    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(SegmentGap)) {
        for (palette in ChangePalette.entries) {
            val colors = remember(settings, dark) { diffColorsFor(settings.copy(changePalette = palette), dark) }
            val label = when (palette) {
                ChangePalette.GREEN_RED -> "Green, red"
                ChangePalette.BLUE_ORANGE -> "Color-blind"
                ChangePalette.ACCENT -> "Theme color"
            }
            Card(label, settings.changePalette == palette, { onChange { it.copy(changePalette = palette) } }, Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                ) {
                    val style = MaterialTheme.typography.bodyMedium
                    val pill = @Composable { background: Color -> Modifier.background(background, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp) }
                    Text("old", pill(colors.removedBg), colors.removedFg, style = style, textDecoration = TextDecoration.LineThrough)
                    Text("new", pill(colors.addedBg), colors.addedFg, style = style)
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
    // On the color it has around it in the window.
    Column(
        modifier = Modifier
            .clip(ui.shapes.card)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(6.dp)
            .clip(ui.shapes.inner),
        verticalArrangement = Arrangement.spacedBy(if (settings.showGridLines) RowGap else 0.dp),
    ) {
        rows.forEachIndexed { i, entry ->
            PreviewRow(entry, settings, VisibleColumns(size = false, modified = false), isWide = false, isOdd = i % 2 == 1, showPath = false)
        }
    }
}

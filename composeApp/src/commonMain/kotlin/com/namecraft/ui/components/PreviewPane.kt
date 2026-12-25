package com.namecraft.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.namecraft.engine.DateFormatter
import com.namecraft.engine.SizeFormatter
import com.namecraft.i18n.LocalAppStrings
import com.namecraft.model.AppSettings
import com.namecraft.model.ChangeHighlight
import com.namecraft.model.DiffSegment
import com.namecraft.model.DiffType
import com.namecraft.model.FileItem
import com.namecraft.model.IssueSeverity
import com.namecraft.model.PreviewItem
import com.namecraft.model.RenameTarget
import com.namecraft.model.SortKey
import com.namecraft.state.NameCraftController
import com.namecraft.state.NameCraftUiState
import com.namecraft.ui.theme.DiffColors
import com.namecraft.ui.theme.LocalDiffColors
import com.namecraft.ui.theme.LocalUi

private val SizeColumn = 76.dp
private val DateColumn = 122.dp
private val ColumnGap = 16.dp

@Composable
fun PreviewPane(state: NameCraftUiState, controller: NameCraftController, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val hasSource = state.rootRef != null
    BoxWithConstraints(modifier.background(colors.surfaceContainerLowest)) {
        val isWide = maxWidth >= 540.dp
        val singleRow = maxWidth >= 740.dp
        val columns = VisibleColumns(
            size = state.settings.showSize && maxWidth >= 640.dp,
            modified = state.settings.showModified && maxWidth >= 740.dp,
        )
        Column(Modifier.fillMaxSize()) {
            if (hasSource) {
                Toolbar(state, controller, isWide, singleRow)
                Line()
            }
            if (isWide && hasSource) {
                ColumnHeader(state.settings, columns, controller::sortBy)
                Line()
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (!hasSource) {
                    if (!state.isScanning) StartScreen(state, controller)
                } else if (state.visiblePreviewItems.isEmpty()) {
                    if (!state.isScanning && !state.isPreviewStale) NothingToShow(state)
                } else {
                    PreviewList(state, columns, isWide)
                }
            }
            Progress(state, controller)
            if (hasSource || state.undoStack.isNotEmpty()) {
                Line()
                ActionBar(state, controller, isWide)
            }
        }
    }
}

@Composable
private fun Line() = HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Toolbar(state: NameCraftUiState, controller: NameCraftController, isWide: Boolean, singleRow: Boolean) {
    val s = LocalAppStrings.current
    val ui = LocalUi.current
    val filter: @Composable (Modifier) -> Unit = {
        AppTextField(
            value = state.filterQuery,
            onValueChange = controller::setFilterQuery,
            placeholder = s.filterPlaceholder,
            leadingIcon = Icons.Rounded.Search,
            clearable = true,
            modifier = it,
        )
    }
    val target: @Composable (Modifier) -> Unit = {
        Segmented(
            options = listOf(RenameTarget.FILES_ONLY, RenameTarget.FOLDERS_ONLY, RenameTarget.BOTH),
            selected = state.target,
            onSelect = controller::setTarget,
            labelOf = { option ->
                when (option) {
                    RenameTarget.FILES_ONLY -> s.targetFiles
                    RenameTarget.FOLDERS_ONLY -> s.targetFolders
                    RenameTarget.BOTH -> s.targetBoth
                }
            },
            modifier = it,
            fill = !isWide,
        )
    }
    val options: @Composable () -> Unit = {
        CheckOption(s.includeSubfolders, state.includeSubfolders, controller::setIncludeSubfolders)
        CheckOption(s.includeHidden, state.includeHidden, controller::setIncludeHidden)
        CheckOption(s.changedOnly, state.changedOnly, controller::setChangedOnly)
    }
    if (singleRow) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = ui.edge, vertical = ui.gap),
            horizontalArrangement = Arrangement.spacedBy(ui.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            filter(Modifier.weight(1f))
            target(Modifier)
            options()
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = ui.edge, vertical = ui.gap),
            verticalArrangement = Arrangement.spacedBy(ui.gap),
        ) {
            if (isWide) {
                Row(horizontalArrangement = Arrangement.spacedBy(ui.gap)) {
                    filter(Modifier.weight(1f))
                    target(Modifier)
                }
            } else {
                filter(Modifier.fillMaxWidth())
                target(Modifier.fillMaxWidth())
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(ui.gap)) { options() }
        }
    }
}

internal data class VisibleColumns(val size: Boolean, val modified: Boolean)

@Composable
private fun ColumnHeader(settings: AppSettings, columns: VisibleColumns, onSort: (SortKey) -> Unit) {
    val s = LocalAppStrings.current
    val ui = LocalUi.current

    @Composable
    fun title(text: String, key: SortKey?, modifier: Modifier, end: Boolean = false) {
        val active = key != null && settings.sortKey == key
        Row(
            modifier = modifier
                .then(if (key != null) Modifier.clickable(role = Role.Button) { onSort(key) } else Modifier)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp, if (end) Alignment.End else Alignment.Start),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            if (active) {
                Icon(
                    imageVector = if (settings.sortDescending) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = ui.edge),
        horizontalArrangement = Arrangement.spacedBy(ColumnGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        title(s.currentNameHeader, SortKey.NAME, Modifier.weight(1f).padding(start = if (settings.showIcons) 25.dp else 0.dp))
        title(s.newNameHeader, null, Modifier.weight(1f))
        if (columns.size) title(s.sizeHeader, SortKey.SIZE, Modifier.width(SizeColumn), end = true)
        if (columns.modified) title(s.modifiedHeader, SortKey.MODIFIED, Modifier.width(DateColumn))
    }
}

@Composable
private fun PreviewList(state: NameCraftUiState, columns: VisibleColumns, isWide: Boolean) {
    val settings = state.settings
    val listState = rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            itemsIndexed(state.visiblePreviewItems, key = { _, entry -> entry.item.id }) { index, entry ->
                PreviewRow(entry, settings, columns, isWide, index % 2 == 1, state.includeSubfolders)
                if (settings.showGridLines) Line()
            }
        }
        ListScrollbar(listState, Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(2.dp))
    }
}

@Composable
internal fun PreviewRow(
    entry: PreviewItem,
    settings: AppSettings,
    columns: VisibleColumns,
    isWide: Boolean,
    isOdd: Boolean,
    showPath: Boolean,
) {
    val ui = LocalUi.current
    val colors = MaterialTheme.colorScheme
    val background = when {
        entry.hasBlockingIssue -> colors.errorContainer.copy(alpha = 0.45f)
        settings.stripedRows && isOdd -> colors.surfaceContainerLow
        else -> colors.surfaceContainerLowest
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(background)
            .padding(horizontal = ui.edge, vertical = ui.rowPadding),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(ColumnGap),
            verticalAlignment = if (isWide) Alignment.CenterVertically else Alignment.Top,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                verticalAlignment = if (isWide) Alignment.CenterVertically else Alignment.Top,
            ) {
                if (settings.showIcons) ItemIcon(entry.item)
                Column {
                    if (showPath && entry.item.relativeParentPath.isNotEmpty()) {
                        Text(
                            text = entry.item.relativeParentPath + "/",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Name(entry.oldDiff, settings, entry.isChanged && !isWide, isWide)
                    if (!isWide && entry.isChanged) NewName(entry, settings, isWide = false)
                }
            }
            if (isWide) {
                Box(Modifier.weight(1f)) { if (entry.isChanged) NewName(entry, settings, isWide = true) }
            }
            if (columns.size) {
                val size = if (entry.item.isDirectory) "" else SizeFormatter.format(entry.item.sizeBytes, settings.sizeFormat)
                Detail(size, SizeColumn, TextAlign.End)
            }
            if (columns.modified) {
                Detail(DateFormatter.localDateTime(entry.item.lastModifiedMillis, settings.dateStyle), DateColumn, TextAlign.Start)
            }
        }
        for (issue in entry.issues) {
            val blocking = issue.severity == IssueSeverity.BLOCKING
            val color = if (blocking) colors.error else LocalDiffColors.current.warningFg
            Row(
                modifier = Modifier.padding(start = if (settings.showIcons) 25.dp else 0.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (blocking) Icons.Rounded.ErrorOutline else Icons.Rounded.WarningAmber, null, Modifier.size(14.dp), tint = color)
                Text(issue.message, style = MaterialTheme.typography.bodySmall, color = color)
            }
        }
    }
}

@Composable
private fun ItemIcon(item: FileItem) = Icon(
    imageVector = if (item.isDirectory) Icons.Rounded.Folder else Icons.AutoMirrored.Rounded.InsertDriveFile,
    contentDescription = null,
    modifier = Modifier.padding(top = 1.dp).size(16.dp),
    tint = if (item.isDirectory) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline,
)

@Composable
private fun Detail(text: String, width: Dp, align: TextAlign) = Text(
    text = text,
    modifier = Modifier.width(width),
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    textAlign = align,
    maxLines = 1,
)

@Composable
private fun NewName(entry: PreviewItem, settings: AppSettings, isWide: Boolean) =
    Name(entry.newDiff, settings, isSecondary = false, isWide)

@Composable
private fun Name(segments: List<DiffSegment>, settings: AppSettings, isSecondary: Boolean, isWide: Boolean) = Text(
    text = diffText(segments, settings.changeHighlight, LocalDiffColors.current),
    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = LocalUi.current.nameFont),
    color = if (isSecondary) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
    // Narrow screens wrap, so the end of a long name stays readable.
    maxLines = if (isWide) 1 else 4,
    overflow = TextOverflow.Ellipsis,
)

private fun diffText(segments: List<DiffSegment>, highlight: ChangeHighlight, colors: DiffColors): AnnotatedString =
    buildAnnotatedString {
        for (segment in segments) {
            val added = segment.type == DiffType.ADDED
            if (segment.type == DiffType.UNCHANGED || highlight == ChangeHighlight.OFF) {
                append(segment.text)
                continue
            }
            val style = SpanStyle(
                color = if (added) colors.addedFg else colors.removedFg,
                fontWeight = if (added && highlight == ChangeHighlight.TEXT) FontWeight.SemiBold else null,
                textDecoration = if (added) null else TextDecoration.LineThrough,
            )
            val filled = highlight == ChangeHighlight.FILLED
            withStyle(if (filled) style.copy(background = if (added) colors.addedBg else colors.removedBg) else style) {
                append(segment.text)
            }
        }
    }

@Composable
private fun Progress(state: NameCraftUiState, controller: NameCraftController) {
    if (!state.isScanning && !state.isExecuting) return
    val s = LocalAppStrings.current
    val ui = LocalUi.current
    Line()
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = ui.edge, vertical = ui.gap),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = if (state.isExecuting) s.executingLabel(state.executionDone, state.executionTotal)
                else s.scanningLabel(state.scannedCount),
                style = MaterialTheme.typography.bodySmall,
            )
            val bar = Modifier.fillMaxWidth().height(3.dp)
            if (state.isExecuting) {
                val done = state.executionDone.toFloat() / state.executionTotal.coerceAtLeast(1)
                LinearProgressIndicator(progress = { done.coerceIn(0f, 1f) }, modifier = bar)
            } else {
                LinearProgressIndicator(bar)
            }
        }
        if (state.isScanning) AppButton(s.cancel, controller::cancelScan, kind = ButtonKind.PLAIN)
    }
}

@Composable
private fun ActionBar(state: NameCraftUiState, controller: NameCraftController, isWide: Boolean) {
    val s = LocalAppStrings.current
    val ui = LocalUi.current
    val idle = !state.isExecuting && !state.isScanning
    val buttons: @Composable RowScope.() -> Unit = {
        val grow = if (isWide) Modifier else Modifier.weight(1f)
        if (state.undoStack.isNotEmpty()) {
            AppButton(
                text = s.undoWithCount(state.undoStack.size),
                onClick = controller::undoLastBatch,
                modifier = grow,
                icon = Icons.AutoMirrored.Rounded.Undo,
                enabled = idle,
            )
        }
        if (state.rulesApplied) {
            AppButton(s.applyAgain, controller::reapplyRules, grow, enabled = idle)
        } else {
            AppButton(
                text = s.renameButton(state.summary.changedCount),
                onClick = controller::requestRename,
                modifier = grow,
                kind = ButtonKind.PRIMARY,
                enabled = state.canExecute,
            )
        }
    }
    if (isWide) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = ui.edge, vertical = ui.gap),
            horizontalArrangement = Arrangement.spacedBy(ui.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Status(state, controller, Modifier.weight(1f))
            buttons()
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = ui.edge, vertical = ui.gap),
            verticalArrangement = Arrangement.spacedBy(ui.gap),
        ) {
            Status(state, controller, Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(ui.gap)) { buttons() }
        }
    }
}

@Composable
private fun Status(state: NameCraftUiState, controller: NameCraftController, modifier: Modifier) {
    val s = LocalAppStrings.current
    val summary = state.summary
    val blocked = summary.blockingCount > 0
    Row(
        modifier = modifier.heightIn(min = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = when {
                state.rootRef == null -> ""
                state.rulesApplied -> s.rulesAppliedHint
                blocked -> "${s.summaryConflicts(summary.blockingCount)}. ${s.blockingDisabledHint}"
                else -> listOfNotNull(
                    s.summaryTotal(summary.totalMatched),
                    s.willChange(summary.changedCount).takeIf { state.activeRules.isNotEmpty() },
                    s.warnings(summary.warningCount).takeIf { summary.warningCount > 0 },
                ).joinToString(", ")
            },
            modifier = Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.bodyMedium,
            color = if (blocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (state.issuesOnly || blocked || summary.warningCount > 0) {
            Text(
                text = if (state.issuesOnly) s.showAllItems else s.showIssuesOnly,
                modifier = Modifier
                    .clip(LocalUi.current.cornerSmall)
                    .clickable(role = Role.Button) { controller.setIssuesOnly(!state.issuesOnly) }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun StartScreen(state: NameCraftUiState, controller: NameCraftController) {
    val s = LocalAppStrings.current
    Message(s.previewEmptyTitle, s.previewEmptySubtitle) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            AppButton(s.openFolder, controller::openFolder, kind = ButtonKind.PRIMARY, icon = Icons.Rounded.FolderOpen)
            if (state.platformInfo.supportsFilePicking) AppButton(s.addFiles, controller::addFiles)
        }
        val hint = if (state.platformInfo.supportsDragAndDrop) s.emptyDropHint else state.platformInfo.restrictionNote
        if (hint != null) Hint(hint)
    }
}

@Composable
private fun NothingToShow(state: NameCraftUiState) {
    val s = LocalAppStrings.current
    if (state.summary.totalMatched == 0) Message(s.noItemsTitle, s.noItemsSubtitle)
    else Message(s.noChangesTitle, s.noChangesSubtitle)
}

@Composable
private fun Message(title: String, body: String, extra: @Composable () -> Unit = {}) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = 420.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Hint(body)
            extra()
        }
    }
}

@Composable
private fun Hint(text: String) = Text(
    text = text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    textAlign = TextAlign.Center,
)

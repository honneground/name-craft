package com.namecraft.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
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
import com.namecraft.ui.theme.kindColors

private val SizeColumn = 76.dp
private val DateColumn = 122.dp
private val ColumnGap = 16.dp
private val IconGap = 11.dp

/** Rows are set apart by the window showing through, not by lines. */
internal val RowGap = 2.dp

@Composable
fun PreviewPane(state: NameCraftUiState, controller: NameCraftController, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val hasSource = state.rootRef != null
    val hasActions = hasSource || state.undoStack.isNotEmpty()
    BoxWithConstraints(modifier) {
        val isWide = maxWidth >= 540.dp
        val singleRow = maxWidth >= 800.dp
        val columns = VisibleColumns(
            size = state.settings.showSize && maxWidth >= 640.dp,
            modified = state.settings.showModified && maxWidth >= 740.dp,
        )
        Column(Modifier.fillMaxSize()) {
            if (hasSource) Toolbar(state, controller, isWide, singleRow)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(bottom = if (hasActions) 0.dp else ui.edge)
                    .clip(ui.shapes.panel),
                verticalArrangement = Arrangement.spacedBy(RowGap),
            ) {
                if (!hasSource) {
                    Blank { if (!state.isScanning) StartScreen(state, controller) }
                } else if (state.visiblePreviewItems.isEmpty()) {
                    Blank { if (!state.isScanning && !state.isPreviewStale) NothingToShow(state) }
                } else {
                    if (isWide) ColumnHeader(state.settings, columns, controller::sortBy)
                    PreviewList(state, columns, isWide)
                }
            }
            Progress(state, controller)
            if (hasActions) ActionBar(state, controller, isWide)
        }
    }
}

@Composable
private fun Blank(content: @Composable () -> Unit) = CompositionLocalProvider(LocalInContainer provides true) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceBright)) { content() }
}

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
            pill = true,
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
            modifier = Modifier.fillMaxWidth().padding(bottom = ui.gap),
            horizontalArrangement = Arrangement.spacedBy(ui.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            filter(Modifier.weight(1f))
            if (state.canRenameFolders) target(Modifier)
            options()
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth().padding(bottom = ui.gap),
            verticalArrangement = Arrangement.spacedBy(ui.gap),
        ) {
            if (isWide) {
                Row(horizontalArrangement = Arrangement.spacedBy(ui.gap)) {
                    filter(Modifier.weight(1f))
                    if (state.canRenameFolders) target(Modifier)
                }
            } else {
                filter(Modifier.fillMaxWidth())
                if (state.canRenameFolders) target(Modifier.fillMaxWidth())
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) { options() }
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
                .padding(vertical = 8.dp),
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
        modifier = Modifier
            .fillMaxWidth()
            .clip(ui.shapes.inner)
            .background(MaterialTheme.colorScheme.surfaceBright)
            .padding(horizontal = ui.inset),
        horizontalArrangement = Arrangement.spacedBy(ColumnGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        title(s.currentNameHeader, SortKey.NAME, Modifier.weight(1f).padding(start = if (settings.showIcons) ui.tile + IconGap else 0.dp))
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
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(if (settings.showGridLines) RowGap else 0.dp),
        ) {
            itemsIndexed(state.visiblePreviewItems, key = { _, entry -> entry.item.id }) { index, entry ->
                PreviewRow(
                    entry, settings, columns, isWide, index % 2 == 1, state.includeSubfolders,
                    isLast = index == state.visiblePreviewItems.lastIndex,
                )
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
    /** Closes the container with its round corners, also when the list is shorter than the pane. */
    isLast: Boolean = false,
) {
    val ui = LocalUi.current
    val joint = if (settings.showGridLines) ui.shapes.inner else RoundedCornerShape(0.dp)
    val shape = if (isLast) joint.copy(bottomStart = ui.shapes.panel.bottomStart, bottomEnd = ui.shapes.panel.bottomEnd) else joint
    val colors = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val background = when {
        entry.hasBlockingIssue -> colors.errorContainer.copy(alpha = 0.55f).compositeOver(colors.surfaceBright)
        settings.stripedRows && isOdd -> colors.surfaceContainerLow
        hovered -> lerp(colors.surfaceBright, colors.primaryContainer, 0.45f)
        else -> colors.surfaceBright
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .hoverable(interactions)
            .padding(horizontal = ui.inset, vertical = ui.rowPadding),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(ColumnGap),
            verticalAlignment = if (isWide) Alignment.CenterVertically else Alignment.Top,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(IconGap),
                verticalAlignment = if (isWide || !entry.isChanged) Alignment.CenterVertically else Alignment.Top,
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
                modifier = Modifier.padding(start = if (settings.showIcons) ui.tile + IconGap else 0.dp),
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
private fun ItemIcon(item: FileItem) {
    val ui = LocalUi.current
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val kind = remember(item.name, item.isDirectory) { FileKind.of(item) }
    val (background, foreground) = remember(kind, dark) { kindColors(kind.hue, dark) }
    Box(
        modifier = Modifier.size(ui.tile).background(background, ui.shapes.tile(ui.tile)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(kind.icon, null, Modifier.size(ui.tile * 0.62f), tint = foreground)
    }
}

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
private fun Name(segments: List<DiffSegment>, settings: AppSettings, isSecondary: Boolean, isWide: Boolean) {
    val diff = LocalDiffColors.current
    val filled = settings.changeHighlight == ChangeHighlight.FILLED
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text = diffText(segments, settings.changeHighlight, diff),
        modifier = if (!filled) Modifier else Modifier.drawBehind {
            val text = layout ?: return@drawBehind
            var start = 0
            for (segment in segments) {
                val end = start + segment.text.length
                if (segment.type != DiffType.UNCHANGED) {
                    highlight(text, start, end, if (segment.type == DiffType.ADDED) diff.addedBg else diff.removedBg)
                }
                start = end
            }
        },
        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = LocalUi.current.nameFont),
        color = if (isSecondary) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        // Narrow screens wrap, so the end of a long name stays readable.
        maxLines = if (isWide) 1 else 4,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { layout = it },
    )
}

/** Marks a range of the text with a rounded background, which a text style cannot do. */
private fun DrawScope.highlight(text: TextLayoutResult, start: Int, end: Int, color: Color) {
    val margin = 1.5.dp.toPx()
    for (line in 0 until text.lineCount) {
        val from = maxOf(start, text.getLineStart(line))
        val to = minOf(end, text.getLineEnd(line, visibleEnd = true))
        if (from >= to) continue
        val first = text.getBoundingBox(from)
        val last = text.getBoundingBox(to - 1)
        val left = minOf(first.left, last.left) - margin
        val right = maxOf(first.right, last.right) + margin
        val top = text.getLineTop(line)
        drawRoundRect(color, Offset(left, top), Size(right - left, text.getLineBottom(line) - top), CornerRadius(5.dp.toPx()))
    }
}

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
            withStyle(style) { append(segment.text) }
        }
    }

@Composable
private fun Progress(state: NameCraftUiState, controller: NameCraftController) {
    if (!state.isScanning && !state.isExecuting) return
    val s = LocalAppStrings.current
    val ui = LocalUi.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = ui.gap, end = ui.gap, top = ui.gap),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = if (state.isExecuting) s.executingLabel(state.executionDone, state.executionTotal)
                else s.scanningLabel(state.scannedCount),
                style = MaterialTheme.typography.bodySmall,
            )
            val bar = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)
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
                large = true,
            )
        }
        if (state.rulesApplied) {
            AppButton(s.applyAgain, controller::reapplyRules, grow, enabled = idle, large = true)
        } else {
            AppButton(
                text = s.renameButton(state.summary.changedCount),
                onClick = controller::requestRename,
                modifier = grow,
                kind = ButtonKind.PRIMARY,
                enabled = state.canExecute,
                large = true,
            )
        }
    }
    if (isWide) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = ui.gap, top = ui.gap, bottom = ui.gap),
            horizontalArrangement = Arrangement.spacedBy(ui.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Status(state, controller, Modifier.weight(1f))
            buttons()
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = ui.gap),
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
                    .clip(CircleShape)
                    .clickable(role = Role.Button) { controller.setIssuesOnly(!state.issuesOnly) }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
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
    Message(Icons.Rounded.FolderOpen, s.previewEmptyTitle, s.previewEmptySubtitle) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            AppButton(s.openFolder, controller::openFolder, kind = ButtonKind.PRIMARY, icon = Icons.Rounded.FolderOpen, large = true)
            if (state.platformInfo.supportsFilePicking) AppButton(s.addFiles, controller::addFiles, large = true)
        }
        val hint = if (state.platformInfo.supportsDragAndDrop) s.emptyDropHint else state.platformInfo.restrictionNote
        if (hint != null) Hint(hint)
    }
}

@Composable
private fun NothingToShow(state: NameCraftUiState) {
    val s = LocalAppStrings.current
    if (state.summary.totalMatched == 0) Message(Icons.Rounded.Search, s.noItemsTitle, s.noItemsSubtitle)
    else Message(Icons.Rounded.Search, s.noChangesTitle, s.noChangesSubtitle)
}

@Composable
private fun Message(icon: ImageVector, title: String, body: String, extra: @Composable () -> Unit = {}) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = 420.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Emblem(icon, Modifier.padding(bottom = 10.dp))
            Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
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

package com.namecraft.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.namecraft.i18n.LocalAppStrings
import com.namecraft.model.DiffSegment
import com.namecraft.model.DiffType
import com.namecraft.model.IssueSeverity
import com.namecraft.model.PreviewItem
import com.namecraft.model.PreviewSummary
import com.namecraft.model.RenameTarget
import com.namecraft.ui.theme.LocalDiffColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PreviewPane(
    items: List<PreviewItem>,
    summary: PreviewSummary,
    hasSourceLoaded: Boolean,
    filterQuery: String,
    target: RenameTarget,
    includeSubfolders: Boolean,
    includeHidden: Boolean,
    changedOnly: Boolean,
    isScanning: Boolean,
    scannedCount: Int,
    isExecuting: Boolean,
    executionDone: Int,
    executionTotal: Int,
    canExecute: Boolean,
    undoCount: Int,
    rulesApplied: Boolean,
    issuesOnly: Boolean,
    supportsDrop: Boolean,
    supportsFilePicking: Boolean,
    onOpenFolder: () -> Unit,
    onAddFiles: () -> Unit,
    onToggleIssuesOnly: (Boolean) -> Unit,
    onReapplyRules: () -> Unit,
    onFilterChange: (String) -> Unit,
    onTargetChange: (RenameTarget) -> Unit,
    onToggleSubfolders: (Boolean) -> Unit,
    onToggleHidden: (Boolean) -> Unit,
    onToggleChangedOnly: (Boolean) -> Unit,
    onCancelScan: () -> Unit,
    onExecute: () -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalAppStrings.current
    val diffColors = LocalDiffColors.current

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWidePreview = maxWidth >= 560.dp

        Column(modifier = Modifier.fillMaxSize()) {
            // Integrated slim filter + scope toolbar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isWidePreview) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CompactTextField(
                            value = filterQuery,
                            onValueChange = onFilterChange,
                            placeholder = s.filterPlaceholder,
                            leadingIcon = Icons.Rounded.Search,
                            showClearButton = true,
                            height = 34.dp,
                            cornerRadius = 50.dp,
                            modifier = Modifier.weight(1f),
                        )
                        PillSegmentedControl(
                            options = listOf(RenameTarget.FILES_ONLY, RenameTarget.FOLDERS_ONLY, RenameTarget.BOTH),
                            selected = target,
                            onSelect = onTargetChange,
                            labelOf = {
                                when (it) {
                                    RenameTarget.FILES_ONLY -> s.targetFiles
                                    RenameTarget.FOLDERS_ONLY -> s.targetFolders
                                    RenameTarget.BOTH -> s.targetBoth
                                }
                            },
                            height = 32.dp,
                            expandItems = false,
                        )
                        CompactTogglePill(
                            label = s.includeSubfolders,
                            checked = includeSubfolders,
                            onCheckedChange = onToggleSubfolders,
                            height = 30.dp,
                        )
                        CompactTogglePill(
                            label = s.includeHidden,
                            checked = includeHidden,
                            onCheckedChange = onToggleHidden,
                            height = 30.dp,
                        )
                        CompactTogglePill(
                            label = s.changedOnly,
                            checked = changedOnly,
                            onCheckedChange = onToggleChangedOnly,
                            height = 30.dp,
                        )
                    }
                } else {
                    CompactTextField(
                        value = filterQuery,
                        onValueChange = onFilterChange,
                        placeholder = s.filterPlaceholder,
                        leadingIcon = Icons.Rounded.Search,
                        showClearButton = true,
                        height = 38.dp,
                        cornerRadius = 50.dp,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        PillSegmentedControl(
                            options = listOf(RenameTarget.FILES_ONLY, RenameTarget.FOLDERS_ONLY, RenameTarget.BOTH),
                            selected = target,
                            onSelect = onTargetChange,
                            labelOf = {
                                when (it) {
                                    RenameTarget.FILES_ONLY -> s.targetFiles
                                    RenameTarget.FOLDERS_ONLY -> s.targetFolders
                                    RenameTarget.BOTH -> s.targetBoth
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            height = 30.dp,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            CompactTogglePill(
                                label = s.includeSubfolders,
                                checked = includeSubfolders,
                                onCheckedChange = onToggleSubfolders,
                                height = 28.dp,
                            )
                            CompactTogglePill(
                                label = s.includeHidden,
                                checked = includeHidden,
                                onCheckedChange = onToggleHidden,
                                height = 28.dp,
                            )
                            CompactTogglePill(
                                label = s.changedOnly,
                                checked = changedOnly,
                                onCheckedChange = onToggleChangedOnly,
                                height = 28.dp,
                            )
                        }
                    }
                }

                if (isScanning) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = s.scanningLabel(scannedCount),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(3.dp))
                        }
                        TextButton(onClick = onCancelScan) { Text(s.cancel) }
                    }
                }

                if (isExecuting) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = s.executingLabel(executionDone, executionTotal),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.height(4.dp))
                        val progress = if (executionTotal > 0) executionDone.toFloat() / executionTotal else 0f
                        LinearProgressIndicator(
                            progress = { progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(3.dp),
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            // Column Header + Compact Status Pills (aligned pixel-for-pixel with diff columns)
            val statPills: @Composable () -> Unit = {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    MiniStatPill(
                        text = s.summaryTotal(summary.totalMatched),
                        bg = MaterialTheme.colorScheme.surfaceContainerHigh,
                        fg = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (summary.changedCount > 0) {
                        MiniStatPill(
                            text = s.summaryChanged(summary.changedCount),
                            bg = MaterialTheme.colorScheme.primaryContainer,
                            fg = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    if (summary.blockingCount > 0) {
                        MiniStatPill(
                            text = s.summaryConflicts(summary.blockingCount),
                            bg = MaterialTheme.colorScheme.errorContainer,
                            fg = MaterialTheme.colorScheme.onErrorContainer,
                            onClick = { onToggleIssuesOnly(!issuesOnly) },
                        )
                    }
                    if (summary.warningCount > 0) {
                        MiniStatPill(
                            text = s.summaryWarnings(summary.warningCount),
                            bg = diffColors.warningBg,
                            fg = diffColors.warningFg,
                            onClick = { onToggleIssuesOnly(!issuesOnly) },
                        )
                    }
                }
            }
            if (hasSourceLoaded) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.75f))
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isWidePreview) {
                    Spacer(Modifier.width(24.dp))
                    Text(
                        text = s.currentNameHeader.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, letterSpacing = 0.5.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(33.dp))
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = s.newNameHeader.uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, letterSpacing = 0.5.sp),
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        statPills()
                    }
                } else {
                    Text(
                        text = "${s.currentNameHeader} → ${s.newNameHeader}".uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, letterSpacing = 0.5.sp),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    statPills()
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            }

            // High-Density Flat Diff List
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    !hasSourceLoaded && !isScanning -> {
                        EmptyPreviewState(
                            title = s.previewEmptyTitle,
                            subtitle = s.previewEmptySubtitle,
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(top = 8.dp),
                            ) {
                                Button(onClick = onOpenFolder) {
                                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(s.openFolder)
                                }
                                if (supportsFilePicking) {
                                    OutlinedButton(onClick = onAddFiles) { Text(s.addFiles) }
                                }
                            }
                            if (supportsDrop) {
                                Text(
                                    text = s.emptyDropHint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    items.isEmpty() && !isScanning -> {
                        EmptyPreviewState(
                            title = if (summary.totalMatched == 0) s.noItemsTitle else s.noChangesTitle,
                            subtitle = if (summary.totalMatched == 0) s.noItemsSubtitle else s.noChangesSubtitle,
                        )
                    }
                    else -> {
                        val listState = rememberLazyListState()
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(vertical = 2.dp),
                        ) {
                            items(
                                items = items,
                                key = { it.item.id },
                            ) { entry ->
                                DiffTableRow(
                                    entry = entry,
                                    isWide = isWidePreview,
                                    showSubfolderPath = includeSubfolders,
                                )
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                )
                            }
                        }
                        ListScrollbar(
                            state = listState,
                            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(2.dp),
                        )
                    }
                }
            }

            // Sticky Footer Action Bar
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.7f))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                ) {
                    val dotColor = when {
                        summary.blockingCount > 0 -> MaterialTheme.colorScheme.error
                        isExecuting || summary.changedCount > 0 -> MaterialTheme.colorScheme.primary
                        rulesApplied -> diffColors.addedFg
                        else -> MaterialTheme.colorScheme.outline
                    }
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(dotColor),
                    )
                    Text(
                        text = when {
                            isExecuting -> s.executingFooter
                            rulesApplied -> if (isWidePreview) s.rulesAppliedHint else s.rulesAppliedHintCompact
                            summary.blockingCount > 0 -> s.blockingDisabledHint
                            isWidePreview -> s.statusReady
                            else -> s.statusReadyCompact
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = if (summary.blockingCount > 0) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (issuesOnly || summary.blockingCount > 0) {
                        TextButton(
                            onClick = { onToggleIssuesOnly(!issuesOnly) },
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.height(32.dp),
                        ) {
                            Text(if (issuesOnly) s.showAllItems else s.showIssuesOnly, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (undoCount > 0) {
                        FilledTonalButton(
                            onClick = onUndo,
                            enabled = !isExecuting && !isScanning,
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.height(36.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(s.undoWithCount(undoCount), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    if (rulesApplied) {
                        OutlinedButton(
                            onClick = onReapplyRules,
                            enabled = !isExecuting && !isScanning,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.height(36.dp),
                        ) {
                            Text(s.applyAgain, style = MaterialTheme.typography.labelMedium)
                        }
                    } else {
                        Button(
                            onClick = onExecute,
                            enabled = canExecute,
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                            modifier = Modifier.height(36.dp),
                        ) {
                            Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(s.renameButton(summary.changedCount), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiffTableRow(
    entry: PreviewItem,
    isWide: Boolean,
    showSubfolderPath: Boolean,
) {
    val diffColors = LocalDiffColors.current
    val rowBg = when {
        entry.hasBlockingIssue -> diffColors.errorRowWash
        entry.isChanged -> diffColors.changedRowWash
        else -> Color.Transparent
    }
    val monoStyle = MaterialTheme.typography.bodySmall.copy(
        fontFamily = FontFamily.Monospace,
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        if (isWide) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = if (entry.item.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Description,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = if (entry.item.isDirectory) MaterialTheme.colorScheme.tertiary
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                )
                Spacer(Modifier.width(9.dp))
                Column(modifier = Modifier.weight(1f)) {
                    if (showSubfolderPath && entry.item.relativeParentPath.isNotEmpty()) {
                        Text(
                            text = entry.item.relativeParentPath + "/",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = buildDiffText(entry.oldDiff, diffColors.addedBg, diffColors.addedFg, diffColors.removedBg, diffColors.removedFg),
                        style = monoStyle,
                        color = if (entry.isChanged) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.padding(horizontal = 10.dp).size(13.dp),
                    tint = if (entry.isChanged) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outlineVariant,
                )
                Text(
                    text = buildDiffText(entry.newDiff, diffColors.addedBg, diffColors.addedFg, diffColors.removedBg, diffColors.removedFg),
                    style = monoStyle.copy(fontWeight = if (entry.isChanged) FontWeight.Medium else FontWeight.Normal),
                    color = when {
                        entry.hasBlockingIssue -> MaterialTheme.colorScheme.error
                        entry.isChanged -> MaterialTheme.colorScheme.onSurface
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        } else {
            // Compact mobile 2-line layout so long names breathe comfortably.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Icon(
                    imageVector = if (entry.item.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Description,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = if (entry.item.isDirectory) MaterialTheme.colorScheme.tertiary
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                )
                Column(modifier = Modifier.weight(1f)) {
                    if (showSubfolderPath && entry.item.relativeParentPath.isNotEmpty()) {
                        Text(
                            text = entry.item.relativeParentPath + "/",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = buildDiffText(entry.oldDiff, diffColors.addedBg, diffColors.addedFg, diffColors.removedBg, diffColors.removedFg),
                        style = monoStyle,
                        color = if (entry.isChanged) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (entry.isChanged || entry.hasBlockingIssue) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SubdirectoryArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(13.dp),
                        tint = if (entry.hasBlockingIssue) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = buildDiffText(entry.newDiff, diffColors.addedBg, diffColors.addedFg, diffColors.removedBg, diffColors.removedFg),
                        style = monoStyle.copy(fontWeight = FontWeight.Medium),
                        color = if (entry.hasBlockingIssue) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        if (entry.issues.isNotEmpty()) {
            Column(
                modifier = Modifier.padding(start = 24.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                for (issue in entry.issues) {
                    val isBlocking = issue.severity == IssueSeverity.BLOCKING
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = if (isBlocking) Icons.Rounded.ErrorOutline else Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = if (isBlocking) MaterialTheme.colorScheme.error else diffColors.warningFg,
                        )
                        Text(
                            text = issue.message,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = if (isBlocking) MaterialTheme.colorScheme.error else diffColors.warningFg,
                        )
                    }
                }
            }
        }
    }
}

private fun buildDiffText(
    segments: List<DiffSegment>,
    addedBg: Color,
    addedFg: Color,
    removedBg: Color,
    removedFg: Color,
): AnnotatedString = buildAnnotatedString {
    for (seg in segments) {
        when (seg.type) {
            DiffType.UNCHANGED -> append(seg.text)
            DiffType.ADDED -> {
                pushStyle(SpanStyle(background = addedBg, color = addedFg, fontWeight = FontWeight.SemiBold))
                append(seg.text)
                pop()
            }
            DiffType.REMOVED -> {
                pushStyle(SpanStyle(background = removedBg, color = removedFg, textDecoration = TextDecoration.LineThrough))
                append(seg.text)
                pop()
            }
        }
    }
}

@Composable
private fun MiniStatPill(
    text: String,
    bg: Color,
    fg: Color,
    onClick: (() -> Unit)? = null,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
private fun EmptyPreviewState(
    title: String,
    subtitle: String,
    actions: @Composable () -> Unit = {},
) {
    Box(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.DriveFileRenameOutline,
                    contentDescription = null,
                    modifier = Modifier.size(26.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            actions()
        }
    }
}

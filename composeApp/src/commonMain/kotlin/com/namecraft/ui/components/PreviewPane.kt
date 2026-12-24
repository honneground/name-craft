package com.namecraft.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.namecraft.i18n.LocalAppStrings
import com.namecraft.model.DiffSegment
import com.namecraft.model.DiffType
import com.namecraft.model.IssueSeverity
import com.namecraft.model.PreviewItem
import com.namecraft.model.PreviewSummary
import com.namecraft.ui.theme.LocalDiffColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PreviewPane(
    items: List<PreviewItem>,
    summary: PreviewSummary,
    hasSourceLoaded: Boolean,
    showSubfolderPaths: Boolean,
    isScanning: Boolean,
    scannedCount: Int,
    isExecuting: Boolean,
    executionDone: Int,
    executionTotal: Int,
    canExecute: Boolean,
    undoCount: Int,
    onCancelScan: () -> Unit,
    onExecute: () -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalAppStrings.current
    val diffColors = LocalDiffColors.current

    Column(modifier = modifier.fillMaxSize()) {
        // Summary strip
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SummaryBadge(
                        text = s.summaryTotal(summary.totalMatched),
                        container = MaterialTheme.colorScheme.surfaceContainerHigh,
                        content = MaterialTheme.colorScheme.onSurface,
                    )
                    SummaryBadge(
                        text = s.summaryChanged(summary.changedCount),
                        container = if (summary.changedCount > 0) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh,
                        content = if (summary.changedCount > 0) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (summary.blockingCount > 0) {
                        SummaryBadge(
                            text = s.summaryConflicts(summary.blockingCount),
                            container = MaterialTheme.colorScheme.errorContainer,
                            content = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                    if (summary.warningCount > 0) {
                        SummaryBadge(
                            text = s.summaryWarnings(summary.warningCount),
                            container = diffColors.warningBg,
                            content = diffColors.warningFg,
                        )
                    }
                }

                if (isScanning) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                s.scanningLabel(scannedCount),
                                style = MaterialTheme.typography.labelMedium,
                            )
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        TextButton(onClick = onCancelScan) {
                            Text(s.cancel)
                        }
                    }
                }

                if (isExecuting) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(
                            s.executingLabel(executionDone, executionTotal),
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Spacer(Modifier.height(4.dp))
                        val progress = if (executionTotal > 0) executionDone.toFloat() / executionTotal else 0f
                        LinearProgressIndicator(
                            progress = { progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                // Table column header
                if (items.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = s.currentNameHeader,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(28.dp))
                        Text(
                            text = s.newNameHeader,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
        }

        // List or empty state
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                !hasSourceLoaded && !isScanning -> {
                    EmptyStateCard(
                        title = s.previewEmptyTitle,
                        subtitle = s.previewEmptySubtitle,
                    )
                }
                items.isEmpty() && !isScanning -> {
                    EmptyStateCard(
                        title = s.noChangesTitle,
                        subtitle = s.noChangesSubtitle,
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(
                            items = items,
                            key = { it.item.id },
                        ) { entry ->
                            PreviewRow(
                                entry = entry,
                                showSubfolderPath = showSubfolderPaths,
                            )
                        }
                    }
                }
            }
        }

        // Bottom execution bar
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (summary.blockingCount > 0) s.blockingDisabledHint else s.statusReady,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (summary.blockingCount > 0) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (undoCount > 0) {
                            OutlinedButton(
                                onClick = onUndo,
                                enabled = !isExecuting && !isScanning,
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(s.undoWithCount(undoCount))
                            }
                        }
                        Button(
                            onClick = onExecute,
                            enabled = canExecute,
                        ) {
                            Icon(
                                Icons.Rounded.DriveFileRenameOutline,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(s.renameButton(summary.changedCount))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewRow(
    entry: PreviewItem,
    showSubfolderPath: Boolean,
) {
    val diffColors = LocalDiffColors.current
    val containerColor = when {
        entry.hasBlockingIssue -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
        entry.isChanged -> MaterialTheme.colorScheme.surfaceContainerLow
        else -> MaterialTheme.colorScheme.surface
    }

    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.elevatedCardColors(containerColor = containerColor),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = if (entry.isChanged) 1.dp else 0.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (showSubfolderPath && entry.item.relativeParentPath.isNotEmpty()) {
                Text(
                    text = entry.item.relativeParentPath,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = if (entry.item.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Description,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (entry.item.isDirectory) MaterialTheme.colorScheme.tertiary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = buildDiffAnnotatedString(
                        segments = entry.oldDiff,
                        addedBg = diffColors.addedBg,
                        addedFg = diffColors.addedFg,
                        removedBg = diffColors.removedBg,
                        removedFg = diffColors.removedFg,
                    ),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    color = if (entry.isChanged) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.padding(horizontal = 8.dp).size(16.dp),
                    tint = if (entry.isChanged) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outlineVariant,
                )
                Text(
                    text = buildDiffAnnotatedString(
                        segments = entry.newDiff,
                        addedBg = diffColors.addedBg,
                        addedFg = diffColors.addedFg,
                        removedBg = diffColors.removedBg,
                        removedFg = diffColors.removedFg,
                    ),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = if (entry.isChanged) FontWeight.Medium else FontWeight.Normal,
                    ),
                    color = when {
                        entry.hasBlockingIssue -> MaterialTheme.colorScheme.error
                        entry.isChanged -> MaterialTheme.colorScheme.onSurface
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            if (entry.issues.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (issue in entry.issues) {
                        val isBlocking = issue.severity == IssueSeverity.BLOCKING
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = if (isBlocking) Icons.Rounded.ErrorOutline else Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = if (isBlocking) MaterialTheme.colorScheme.error else diffColors.warningFg,
                            )
                            Text(
                                text = issue.message,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isBlocking) MaterialTheme.colorScheme.error else diffColors.warningFg,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun buildDiffAnnotatedString(
    segments: List<DiffSegment>,
    addedBg: Color,
    addedFg: Color,
    removedBg: Color,
    removedFg: Color,
): AnnotatedString = buildAnnotatedString {
    for (segment in segments) {
        when (segment.type) {
            DiffType.UNCHANGED -> append(segment.text)
            DiffType.ADDED -> {
                pushStyle(
                    SpanStyle(
                        background = addedBg,
                        color = addedFg,
                        fontWeight = FontWeight.SemiBold,
                    )
                )
                append(segment.text)
                pop()
            }
            DiffType.REMOVED -> {
                pushStyle(
                    SpanStyle(
                        background = removedBg,
                        color = removedFg,
                        textDecoration = TextDecoration.LineThrough,
                    )
                )
                append(segment.text)
                pop()
            }
        }
    }
}

@Composable
private fun SummaryBadge(
    text: String,
    container: Color,
    content: Color,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(container)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = content,
        )
    }
}

@Composable
private fun EmptyStateCard(
    title: String,
    subtitle: String,
) {
    Box(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.DriveFileRenameOutline,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

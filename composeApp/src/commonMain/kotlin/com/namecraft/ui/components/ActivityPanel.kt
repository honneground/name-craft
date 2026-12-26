package com.namecraft.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.namecraft.engine.DateFormatter
import com.namecraft.i18n.LocalAppStrings
import com.namecraft.model.ActivityLogEntry
import com.namecraft.model.LogLevel
import com.namecraft.ui.theme.LocalDiffColors
import com.namecraft.ui.theme.LocalUi

/** Everything that was renamed or undone, newest first, grouped by day. */
@Composable
fun ActivityPanel(
    entries: List<ActivityLogEntry>,
    onCopy: () -> Unit,
    onClear: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalAppStrings.current
    val ui = LocalUi.current
    Column(modifier) {
        SideHeader(s.activityLog, onClose)
        if (entries.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(ui.inset),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
            ) {
                Emblem(Icons.Rounded.History)
                Text(s.activityLogEmpty, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Column
        }
        val days = remember(entries) { entries.groupBy { DateFormatter.localIsoDate(it.timestampMillis) } }
        LazyColumn(
            modifier = Modifier.weight(1f).padding(horizontal = ui.edge, vertical = ui.gap).clip(ui.shapes.card),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for ((day, items) in days) {
                item(key = "day $day") { Box(Modifier.padding(top = 8.dp, bottom = 4.dp)) { GroupTitle(day) } }
                itemsIndexed(items, key = { _, entry -> entry.id }) { index, entry ->
                    EntryRow(entry, isFirst = index == 0, isLast = index == items.lastIndex)
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = ui.edge, end = ui.edge, bottom = ui.edge),
            horizontalArrangement = Arrangement.spacedBy(ui.gap),
        ) {
            AppButton(s.copyLog, onCopy, Modifier.weight(1f), icon = Icons.Rounded.ContentCopy)
            AppButton(s.clearRules, onClear, kind = ButtonKind.PLAIN)
        }
    }
}

@Composable
private fun EntryRow(entry: ActivityLogEntry, isFirst: Boolean, isLast: Boolean) {
    val ui = LocalUi.current
    val colors = MaterialTheme.colorScheme
    val diff = LocalDiffColors.current
    val outer = ui.shapes.card
    val joint = ui.shapes.inner
    val shape = joint.copy(
        topStart = if (isFirst) outer.topStart else joint.topStart,
        topEnd = if (isFirst) outer.topEnd else joint.topEnd,
        bottomStart = if (isLast) outer.bottomStart else joint.bottomStart,
        bottomEnd = if (isLast) outer.bottomEnd else joint.bottomEnd,
    )
    val (icon, background, foreground) = when (entry.level) {
        LogLevel.SUCCESS -> Triple(Icons.Rounded.Check, diff.addedBg, diff.addedFg)
        LogLevel.WARNING -> Triple(Icons.Rounded.PriorityHigh, colors.tertiaryContainer, colors.onTertiaryContainer)
        LogLevel.ERROR -> Triple(Icons.Rounded.PriorityHigh, colors.errorContainer, colors.onErrorContainer)
        LogLevel.INFO -> Triple(Icons.Rounded.Info, colors.secondaryContainer, colors.onSecondaryContainer)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceContainer)
            .padding(horizontal = 14.dp, vertical = ui.rowPadding + 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(28.dp).background(background, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(16.dp), tint = foreground)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (entry.targetName.isNotEmpty()) {
                val names = MaterialTheme.typography.bodyMedium.copy(fontFamily = ui.nameFont)
                Text(entry.sourceName, style = names, color = colors.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("→ ${entry.targetName}", style = names, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text(entry.message, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        Text(
            text = DateFormatter.localTimeOfDay(entry.timestampMillis).take(5),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
    }
}

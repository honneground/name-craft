package com.namecraft.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.namecraft.i18n.SettingsStrings
import com.namecraft.ui.theme.LocalUi
import com.namecraft.ui.theme.Motion

/** A sheet with a few pages of options. Every change applies at once, so there is nothing to confirm or to lose. */
@Composable
internal fun <T> OptionsSheet(
    title: String,
    pages: List<T>,
    page: T,
    onPage: (T) -> Unit,
    titleOf: (T) -> String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.(T) -> Unit,
) {
    val ui = LocalUi.current
    Column(modifier) {
        SheetHeader(title, onClose)
        Segmented(
            options = pages,
            selected = page,
            onSelect = onPage,
            labelOf = titleOf,
            modifier = Modifier.fillMaxWidth().padding(start = ui.edge, end = ui.edge, top = ui.gap),
        )
        AnimatedContent(
            targetState = page,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            transitionSpec = { Motion.sideways(pages.indexOf(targetState) > pages.indexOf(initialState)) },
        ) { shown ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = ui.edge, vertical = ui.gap)
                    .clip(ui.shapes.card)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(ui.section),
            ) { content(shown) }
        }
    }
}

/** Asks first, since it undoes many choices at once. */
@Composable
internal fun RestoreDefaults(title: String, body: String, onReset: () -> Unit) {
    var confirming by remember { mutableStateOf(false) }
    AppButton(SettingsStrings.RESET, { confirming = true })
    if (confirming) {
        ConfirmDialog(
            title = title,
            body = body,
            confirmLabel = SettingsStrings.RESET,
            onConfirm = {
                confirming = false
                onReset()
            },
            onDismiss = { confirming = false },
        )
    }
}

internal val SegmentGap = 2.dp

/** Settings that belong together: segments with a hairline of space, round only at the outside. */
@Composable
internal fun SettingsGroup(title: String?, content: @Composable ColumnScope.() -> Unit) {
    val ui = LocalUi.current
    Column(verticalArrangement = Arrangement.spacedBy(ui.gap)) {
        if (title != null) GroupTitle(title)
        CompositionLocalProvider(LocalInContainer provides true) {
            Column(
                modifier = Modifier.clip(ui.shapes.card).animateContentSize(Motion.calm()),
                verticalArrangement = Arrangement.spacedBy(SegmentGap),
                content = content,
            )
        }
    }
}

@Composable
internal fun GroupTitle(title: String) = Text(
    text = title,
    modifier = Modifier.padding(start = LocalUi.current.inset, top = 4.dp),
    style = MaterialTheme.typography.titleSmall,
    color = MaterialTheme.colorScheme.primary,
)

@Composable
internal fun Segment(
    modifier: Modifier,
    arrangement: Arrangement.Horizontal = Arrangement.spacedBy(16.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val ui = LocalUi.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ui.shapes.inner)
            .background(MaterialTheme.colorScheme.surfaceBright)
            .then(modifier)
            .padding(horizontal = ui.inset, vertical = ui.rowPadding + 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = arrangement,
        content = content,
    )
}

@Composable
internal fun SettingLabel(title: String, hint: String?, modifier: Modifier = Modifier) {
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
) = Segment(Modifier) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(LocalUi.current.gap)) {
        SettingLabel(title, hint)
        Segmented(options, selected, onSelect, labelOf, Modifier.fillMaxWidth())
    }
}

/** Like [ChoiceSetting], for more options than fit in one row. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> ChipSetting(
    title: String,
    hint: String?,
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
) = Segment(Modifier) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(LocalUi.current.gap)) {
        SettingLabel(title, hint)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (option in options) Choice(labelOf(option), option == selected) { onSelect(option) }
        }
    }
}

@Composable
internal fun SwitchSetting(title: String, hint: String?, checked: Boolean, onChange: (Boolean) -> Unit) =
    Segment(Modifier.toggleable(checked, role = Role.Switch, onValueChange = onChange)) {
        SettingLabel(title, hint, Modifier.weight(1f))
        AppSwitch(checked, null, title)
    }

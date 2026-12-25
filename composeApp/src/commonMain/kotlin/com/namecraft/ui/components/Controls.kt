package com.namecraft.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.namecraft.ui.theme.LocalUi

enum class ButtonKind { PRIMARY, SECONDARY, PLAIN, DANGER }

@Composable
fun AppButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.SECONDARY,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val ui = LocalUi.current
    val colors = MaterialTheme.colorScheme
    val background = when (kind) {
        ButtonKind.PRIMARY -> if (enabled) colors.primary else colors.surfaceContainerHighest
        ButtonKind.DANGER -> colors.error
        ButtonKind.SECONDARY -> colors.surfaceContainerLowest
        ButtonKind.PLAIN -> Color.Transparent
    }
    val foreground = when (kind) {
        ButtonKind.PRIMARY -> if (enabled) colors.onPrimary else colors.onSurfaceVariant
        ButtonKind.DANGER -> colors.onError
        ButtonKind.SECONDARY -> colors.onSurface
        ButtonKind.PLAIN -> colors.primary
    }
    Row(
        modifier = modifier
            .height(ui.control)
            .alpha(if (enabled || kind == ButtonKind.PRIMARY) 1f else 0.45f)
            .clip(ui.corner)
            .background(background)
            .then(if (kind == ButtonKind.SECONDARY) Modifier.border(1.dp, colors.outline.copy(alpha = 0.7f), ui.corner) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (kind == ButtonKind.PLAIN) 8.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = foreground)
        Text(text, style = MaterialTheme.typography.labelLarge, color = foreground, maxLines = 1)
    }
}

/** Icon-only button that names itself on hover and long press. */
@Composable
fun IconAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = LocalUi.current.control,
) {
    WithTooltip(label) {
        Box(
            modifier = modifier
                .size(size)
                .clip(LocalUi.current.corner)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.35f),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WithTooltip(text: String, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = {
            CompositionLocalProvider(LocalDensity provides density) {
                PlainTooltip { Text(text, style = MaterialTheme.typography.bodySmall) }
            }
        },
        state = rememberTooltipState(),
        content = content,
    )
}

@Composable
fun AppSwitch(
    checked: Boolean,
    /** Null when the surrounding row handles the click. */
    onCheckedChange: ((Boolean) -> Unit)?,
    label: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val track by animateColorAsState(if (checked) colors.primary else colors.surfaceContainerHighest)
    val thumb by animateColorAsState(if (checked) colors.onPrimary else colors.onSurfaceVariant)
    val x by animateDpAsState(if (checked) 17.dp else 3.dp)
    Box(
        modifier = modifier
            .size(width = 34.dp, height = 20.dp)
            .clip(CircleShape)
            .background(track)
            .then(
                if (onCheckedChange == null) Modifier
                else Modifier
                    .toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
                    .semantics { contentDescription = label },
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.offset(x = x).size(14.dp).background(thumb, CircleShape))
    }
}

/** One choice out of a few short ones. */
@Composable
fun <T> Segmented(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    labelOf: (T) -> String,
    modifier: Modifier = Modifier,
    fill: Boolean = true,
) {
    val ui = LocalUi.current
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .height(ui.control)
            .clip(ui.corner)
            .background(colors.surfaceContainerHigh)
            .padding(2.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (option in options) {
            val isSelected = option == selected
            val background by animateColorAsState(
                if (isSelected) colors.primaryContainer else colors.primaryContainer.copy(alpha = 0f),
            )
            Box(
                modifier = (if (fill) Modifier.weight(1f) else Modifier)
                    .fillMaxHeight()
                    .clip(ui.cornerSmall)
                    .background(background)
                    .selectable(isSelected, role = Role.RadioButton) { onSelect(option) }
                    .padding(horizontal = if (fill) 4.dp else 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = labelOf(option),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSelected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** An option that is on or off, small enough for a toolbar. */
@Composable
fun CheckOption(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ui = LocalUi.current
    val colors = MaterialTheme.colorScheme
    // Stays a box at every corner setting; a circle would read as a radio button.
    val shape = if (ui.cornerSmall.topStart.toPx(Size.Zero, LocalDensity.current) == 0f) RectangleShape else RoundedCornerShape(4.dp)
    val box by animateColorAsState(if (checked) colors.primary else colors.surfaceContainerLowest)
    Row(
        modifier = modifier
            .heightIn(min = (ui.control - 6.dp))
            .clip(ui.cornerSmall)
            .toggleable(checked, role = Role.Checkbox, onValueChange = onCheckedChange)
            .padding(end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .clip(shape)
                .background(box)
                .border(1.dp, if (checked) colors.primary else colors.outline, shape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) Icon(Icons.Rounded.Check, null, Modifier.size(12.dp), tint = colors.onPrimary)
        }
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (checked) colors.onSurface else colors.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    label: String? = null,
    leadingIcon: ImageVector? = null,
    clearable: Boolean = false,
    isError: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    /** Shows the text in the font chosen for file names. */
    isName: Boolean = false,
    fontFamily: FontFamily? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onFocusChange: (Boolean) -> Unit = {},
) {
    val ui = LocalUi.current
    val colors = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    val border by animateColorAsState(
        when {
            isError -> colors.error
            focused -> colors.primary
            else -> colors.outline.copy(alpha = 0.7f)
        },
    )
    val textStyle = MaterialTheme.typography.bodyMedium.copy(
        color = colors.onSurface,
        fontFamily = fontFamily ?: if (isName) ui.nameFont else null,
    )

    Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (label != null) FieldLabel(label)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = if (singleLine) 1 else 10,
            textStyle = textStyle,
            cursorBrush = SolidColor(colors.primary),
            keyboardOptions = keyboardOptions,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = label ?: placeholder }
                .onFocusChanged {
                    focused = it.isFocused
                    onFocusChange(it.isFocused)
                },
            decorationBox = { field ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (singleLine) Modifier.height(ui.control) else Modifier)
                        .background(colors.surfaceContainerLowest, ui.corner)
                        .border(if (focused || isError) 1.5.dp else 1.dp, border, ui.corner)
                        .padding(horizontal = 10.dp, vertical = if (singleLine) 0.dp else 8.dp),
                    verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    if (leadingIcon != null) {
                        Icon(leadingIcon, null, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
                    }
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty()) {
                            Text(
                                text = placeholder,
                                style = textStyle,
                                color = colors.onSurfaceVariant.copy(alpha = 0.75f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        field()
                    }
                    if (clearable && value.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear",
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button) { onValueChange("") }
                                .padding(3.dp),
                            tint = colors.onSurfaceVariant,
                        )
                    }
                }
            },
        )
    }
}

/**
 * Whole-number field that can be emptied and retyped: [onValueChange] only sees complete numbers
 * within [range], and leaving the field shows the value in effect again.
 */
@Composable
fun IntField(
    value: Int,
    onValueChange: (Int) -> Unit,
    range: IntRange,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String = "",
) {
    var text by remember { mutableStateOf(value.toString()) }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(value, focused) {
        if (!focused || (text.toIntOrNull() ?: value) != value) text = value.toString()
    }
    AppTextField(
        value = text,
        onValueChange = { input ->
            val cleaned = input.filterIndexed { i, ch -> ch in '0'..'9' || (ch == '-' && i == 0 && range.first < 0) }
            val number = cleaned.toIntOrNull()
            if (number == null) {
                // Keep "" and "-" as steps on the way to a number; drop anything too large.
                if (cleaned.none { it.isDigit() }) text = cleaned
            } else {
                val accepted = number.coerceIn(range)
                text = if (accepted == number) cleaned else accepted.toString()
                onValueChange(accepted)
            }
        },
        modifier = modifier,
        placeholder = placeholder,
        label = label,
        isError = focused && text.toIntOrNull() == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        onFocusChange = { focused = it },
    )
}

@Composable
fun FieldLabel(text: String, modifier: Modifier = Modifier) = Text(
    text = text,
    modifier = modifier,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
)

/** A titled group of controls; separation comes from space, not from another box. */
@Composable
fun Section(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(LocalUi.current.gap)) {
        Row(
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            trailing?.invoke()
        }
        content()
    }
}

/** A line with a text on the left and a switch on the right; the whole line is clickable. */
@Composable
fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(LocalUi.current.cornerSmall)
            .toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        AppSwitch(checked, null, label)
    }
}

package com.namecraft.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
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
import com.namecraft.i18n.LocalAppStrings
import com.namecraft.model.EditorMode
import com.namecraft.ui.theme.LocalUi
import com.namecraft.ui.theme.selection
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class ButtonKind { PRIMARY, SECONDARY, PLAIN, DANGER }

/** Whether the controls lie in a container rather than directly on the window. */
val LocalInContainer = staticCompositionLocalOf { false }

/** Background of fields and unselected choices, always set off from what is behind them. */
@Composable
fun wellColor(): Color =
    if (LocalInContainer.current) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceBright

/** A rounded container for things that belong together. */
@Composable
fun Panel(
    modifier: Modifier = Modifier,
    shape: Shape = LocalUi.current.shapes.panel,
    content: @Composable ColumnScope.() -> Unit,
) {
    val ui = LocalUi.current
    CompositionLocalProvider(LocalInContainer provides true) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceBright)
                .animateContentSize()
                .padding(ui.inset),
            verticalArrangement = Arrangement.spacedBy(ui.gap),
            content = content,
        )
    }
}

/** Corners give way under the finger and spring back. */
@Composable
private fun pressShape(interactions: InteractionSource, radius: Dp): RoundedCornerShape {
    val pressed by interactions.collectIsPressedAsState()
    val animated by animateDpAsState(
        targetValue = if (pressed) radius * 0.5f else radius,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
    )
    return RoundedCornerShape(animated.coerceAtLeast(0.dp))
}

@Composable
fun AppButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.SECONDARY,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    /** For the one action a screen is about. */
    large: Boolean = false,
    /** Of a plain button that is on a colored card, where the main color may be hard to read. */
    plainColor: Color = MaterialTheme.colorScheme.primary,
) {
    val ui = LocalUi.current
    val colors = MaterialTheme.colorScheme
    val background by animateColorAsState(when (kind) {
        ButtonKind.PRIMARY -> if (enabled) colors.primary else colors.surfaceContainerHighest
        ButtonKind.DANGER -> colors.error
        ButtonKind.SECONDARY -> colors.secondaryContainer
        ButtonKind.PLAIN -> Color.Transparent
    })
    val foreground by animateColorAsState(when (kind) {
        ButtonKind.PRIMARY -> if (enabled) colors.onPrimary else colors.onSurfaceVariant
        ButtonKind.DANGER -> colors.onError
        ButtonKind.SECONDARY -> colors.onSecondaryContainer
        ButtonKind.PLAIN -> plainColor
    })
    val strength by animateFloatAsState(if (enabled || kind == ButtonKind.PRIMARY) 1f else 0.45f)
    val height = if (large) ui.control + 8.dp else ui.control
    val interactions = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .height(height)
            .alpha(strength)
            .clip(pressShape(interactions, ui.shapes.buttonRadius(height)))
            .background(background)
            .clickable(interactions, LocalIndication.current, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (kind == ButtonKind.PLAIN) 12.dp else if (large) 24.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = foreground)
        Text(
            text = text,
            style = if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
            color = foreground,
            maxLines = 1,
        )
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
    /** Marks a button whose panel is open. */
    active: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val background by animateColorAsState(if (active) colors.secondaryContainer else colors.secondaryContainer.copy(alpha = 0f))
    WithTooltip(label) {
        Box(
            modifier = modifier
                .size(size)
                .clip(pressShape(interactions, LocalUi.current.shapes.buttonRadius(size)))
                .background(background)
                .clickable(interactions, LocalIndication.current, enabled = enabled, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(20.dp),
                tint = if (active) colors.onSecondaryContainer else colors.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.35f),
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
    val motion = spring<Dp>(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium)
    val thumbSize by animateDpAsState(if (checked) 20.dp else 14.dp, motion)
    val center by animateDpAsState(if (checked) 31.dp else 13.dp, motion)
    Box(
        modifier = modifier
            .size(width = 44.dp, height = 26.dp)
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
        Box(
            modifier = Modifier.offset(x = center - thumbSize / 2).size(thumbSize).background(thumb, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) Icon(Icons.Rounded.Check, null, Modifier.size(14.dp), tint = colors.primary)
        }
    }
}

/** Only the rules pane uses a sliding indicator. Other single-choice groups use [Segmented]. */
@Composable
internal fun EditorModeSwitch(selected: EditorMode, onSelect: (EditorMode) -> Unit) {
    val ui = LocalUi.current
    val colors = MaterialTheme.colorScheme
    val s = LocalAppStrings.current
    val inset = 3.dp
    val shape = ui.shapes.button(ui.control)
    val thumbShape = ui.shapes.button(ui.control - inset * 2)
    val alignment by animateFloatAsState(
        if (selected == EditorMode.SIMPLE) -1f else 1f,
        spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
    )
    Box(
        Modifier
            .height(ui.control)
            .width(IntrinsicSize.Max)
            .clip(shape)
            .background(wellColor())
            .border(1.dp, colors.outline.copy(alpha = 0.55f), shape)
            .padding(inset),
    ) {
        Box(
            Modifier
                .align(BiasAlignment(alignment.coerceIn(-1f, 1f), 0f))
                .fillMaxWidth(0.5f)
                .fillMaxHeight()
                .background(colors.selection, thumbShape),
        )
        Row(Modifier.selectableGroup()) {
            for (mode in EditorMode.entries) {
                val isSelected = mode == selected
                val color by animateColorAsState(if (isSelected) colors.onPrimaryContainer else colors.onSurfaceVariant)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(thumbShape)
                        .selectable(isSelected, role = Role.RadioButton) { onSelect(mode) }
                        .padding(horizontal = 13.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = when (mode) {
                            EditorMode.SIMPLE -> s.modeSimple
                            EditorMode.ADVANCED -> s.modeAdvanced
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = color,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * One choice out of a few short ones, as a connected button group: the parts share small inner
 * corners, and the chosen one rounds itself off from the rest.
 */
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
    val well = wellColor()
    val full = ui.shapes.buttonRadius(ui.control)
    val motion = spring<Dp>(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium)
    Row(modifier.height(ui.control).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        options.forEachIndexed { index, option ->
            val isSelected = option == selected
            val background by animateColorAsState(if (isSelected) colors.primary else well)
            val foreground by animateColorAsState(if (isSelected) colors.onPrimary else colors.onSurfaceVariant)
            val start by animateDpAsState(if (isSelected || index == 0) full else ui.shapes.joint, motion)
            val end by animateDpAsState(if (isSelected || index == options.lastIndex) full else ui.shapes.joint, motion)
            Box(
                modifier = (if (fill) Modifier.weight(1f) else Modifier)
                    .fillMaxHeight()
                    .clip(
                        RoundedCornerShape(
                            topStart = start.coerceAtLeast(0.dp),
                            bottomStart = start.coerceAtLeast(0.dp),
                            topEnd = end.coerceAtLeast(0.dp),
                            bottomEnd = end.coerceAtLeast(0.dp),
                        ),
                    )
                    .background(background)
                    .selectable(isSelected, role = Role.RadioButton) { onSelect(option) }
                    .padding(horizontal = if (fill) 4.dp else 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = labelOf(option),
                    style = MaterialTheme.typography.labelLarge,
                    color = foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** A small pill for a wrapping group: an action, or one choice of several. */
@Composable
fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    val ui = LocalUi.current
    val colors = MaterialTheme.colorScheme
    val height = ui.control - 4.dp
    val interactions = remember { MutableInteractionSource() }
    val background by animateColorAsState(if (selected) colors.primary else wellColor())
    val foreground by animateColorAsState(if (selected) colors.onPrimary else colors.onSurface)
    Box(
        modifier = Modifier
            .height(height)
            .clip(pressShape(interactions, ui.shapes.buttonRadius(height)))
            .background(background)
            .clickable(interactions, LocalIndication.current, role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = foreground,
        )
    }
}

/** An option that is on or off: a pill that fills and gains a check mark. */
@Composable
fun CheckOption(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ui = LocalUi.current
    val colors = MaterialTheme.colorScheme
    val height = ui.control - 4.dp
    val interactions = remember { MutableInteractionSource() }
    val background by animateColorAsState(if (checked) colors.secondaryContainer else wellColor())
    val foreground by animateColorAsState(if (checked) colors.onSecondaryContainer else colors.onSurfaceVariant)
    Row(
        modifier = modifier
            .height(height)
            .clip(pressShape(interactions, ui.shapes.buttonRadius(height)))
            .background(background)
            .toggleable(checked, interactions, LocalIndication.current, role = Role.Checkbox, onValueChange = onCheckedChange)
            .animateContentSize()
            .padding(start = if (checked) 9.dp else 13.dp, end = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (checked) Icon(Icons.Rounded.Check, null, Modifier.size(16.dp), tint = foreground)
        Text(label, style = MaterialTheme.typography.labelLarge, color = foreground, maxLines = 1)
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
    /** Fully round, for a search field. */
    pill: Boolean = false,
    onFocusChange: (Boolean) -> Unit = {},
) {
    val ui = LocalUi.current
    val shape = if (pill) ui.shapes.button(ui.control) else ui.shapes.field
    val colors = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    val border by animateColorAsState(
        when {
            isError -> colors.error
            focused -> colors.primary
            else -> colors.primary.copy(alpha = 0f)
        },
    )
    val textStyle = MaterialTheme.typography.bodyMedium.copy(
        color = colors.onSurface,
        fontFamily = fontFamily ?: if (isName) ui.nameFont else MaterialTheme.typography.bodyLarge.fontFamily,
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
                        .background(wellColor(), shape)
                        .border(2.dp, border, shape)
                        .padding(horizontal = 13.dp, vertical = if (singleLine) 0.dp else 8.dp),
                    verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (leadingIcon != null) {
                        Icon(leadingIcon, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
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

/** An explanation that may take several lines. */
@Composable
fun HintText(text: String, modifier: Modifier = Modifier) = Text(
    text = text,
    modifier = modifier,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
fun FieldLabel(text: String, modifier: Modifier = Modifier) = Text(
    text = text,
    modifier = modifier,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
)

/** A titled container of controls. */
@Composable
fun Section(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    Panel(modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 26.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (icon != null) {
                val colors = MaterialTheme.colorScheme
                Box(Modifier.size(28.dp).background(colors.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(17.dp), tint = colors.onPrimaryContainer)
                }
            }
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
            .clip(LocalUi.current.shapes.inner)
            .toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        AppSwitch(checked, null, label)
    }
}

/** An icon on a scalloped shape, to give an empty screen a face. */
@Composable
fun Emblem(icon: ImageVector, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.size(96.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val path = Path()
            for (degree in 0 until 360 step 3) {
                val angle = degree * PI / 180
                val radius = size.minDimension / 2 * (0.93 + 0.07 * cos(angle * 9))
                val x = center.x + (radius * cos(angle)).toFloat()
                val y = center.y + (radius * sin(angle)).toFloat()
                if (degree == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(path, colors.primaryContainer)
        }
        Icon(icon, null, Modifier.size(40.dp), tint = colors.onPrimaryContainer)
    }
}

/** A button with three dots and what [content] puts behind it. */
@Composable
fun MoreMenu(label: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.(close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        IconAction(Icons.Rounded.MoreVert, label, { open = true }, active = open)
        AppMenu(open, { open = false }) { content { open = false } }
    }
}

/** Menus open in a layer of their own, which would drop the interface size. */
@Composable
fun AppMenu(open: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val density = LocalDensity.current
    DropdownMenu(
        expanded = open,
        onDismissRequest = onDismiss,
        shape = LocalUi.current.shapes.card,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        CompositionLocalProvider(LocalDensity provides density) { content() }
    }
}

@Composable
fun MenuItem(label: String, icon: ImageVector? = null, enabled: Boolean = true, onClick: () -> Unit) = DropdownMenuItem(
    text = { Text(label) },
    onClick = onClick,
    // A rounded piece of its own, like all that can be chosen here.
    modifier = Modifier.padding(horizontal = 6.dp).clip(LocalUi.current.shapes.field),
    leadingIcon = icon?.let { { Icon(it, null, Modifier.size(20.dp)) } },
    enabled = enabled,
)

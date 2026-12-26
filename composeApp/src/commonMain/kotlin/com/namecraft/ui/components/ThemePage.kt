package com.namecraft.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.namecraft.i18n.SettingsStrings
import com.namecraft.model.AppSettings
import com.namecraft.model.CornerStyle
import com.namecraft.model.DarkStyle
import com.namecraft.model.SurfaceTint
import com.namecraft.model.ThemeMode
import com.namecraft.model.UiDensity
import com.namecraft.ui.theme.DiffColors
import com.namecraft.ui.theme.LocalUi
import com.namecraft.ui.theme.Motion
import com.namecraft.ui.theme.Palettes
import com.namecraft.ui.theme.SwatchColors
import com.namecraft.ui.theme.accentWithHue
import com.namecraft.ui.theme.colorSchemeFor
import com.namecraft.ui.theme.diffColorsFor
import com.namecraft.ui.theme.hueOf
import com.namecraft.ui.theme.isDarkTheme
import com.namecraft.ui.theme.spectrum
import com.namecraft.ui.theme.swatchFor
import kotlin.math.roundToInt

private const val PALETTE_COLUMNS = 3

/** The colors the system offers, on platforms that have them. */
class SystemColors(val light: ColorScheme, val dark: ColorScheme)

/**
 * Two decisions that can be made by looking, light or dark and which colors. Everything else is
 * rarely needed and stays folded away.
 */
@Composable
internal fun ThemePage(settings: AppSettings, systemColors: SystemColors?, onChange: ((AppSettings) -> AppSettings) -> Unit) {
    val dark = isDarkTheme(settings)
    CardGroup(SettingsStrings.BRIGHTNESS) { ThemeCards(settings, systemColors, onChange) }
    CardGroup(SettingsStrings.COLORS) { PaletteCards(settings, systemColors, dark, onChange) }
    FineTuning(settings, systemColors != null && settings.useSystemColors, onChange)
}

@Composable
private fun CardGroup(title: String, content: @Composable ColumnScope.() -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(LocalUi.current.gap)) {
        GroupTitle(title)
        content()
    }

@Composable
private fun ThemeCards(settings: AppSettings, systemColors: SystemColors?, onChange: ((AppSettings) -> AppSettings) -> Unit) {
    val fromSystem = systemColors.takeIf { settings.useSystemColors }
    val light = remember(settings, fromSystem) { fromSystem?.light ?: colorSchemeFor(settings, false) }
    val dark = remember(settings, fromSystem) { fromSystem?.dark ?: colorSchemeFor(settings, true) }
    val lightDiff = remember(settings) { diffColorsFor(settings, false) }
    val darkDiff = remember(settings) { diffColorsFor(settings, true) }
    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK, ThemeMode.SYSTEM)) {
            val label = when (mode) {
                ThemeMode.LIGHT -> "Light"
                ThemeMode.DARK -> "Dark"
                ThemeMode.SYSTEM -> "System"
            }
            Card(label, settings.themeMode == mode, { onChange { it.copy(themeMode = mode) } }, Modifier.weight(1f)) {
                Canvas(Modifier.fillMaxWidth().aspectRatio(1.45f)) {
                    if (mode != ThemeMode.DARK) miniature(light, lightDiff)
                    if (mode == ThemeMode.DARK) miniature(dark, darkDiff)
                    if (mode == ThemeMode.SYSTEM) {
                        val half = Path().apply {
                            moveTo(size.width * 0.62f, 0f)
                            lineTo(size.width, 0f)
                            lineTo(size.width, size.height)
                            lineTo(size.width * 0.38f, size.height)
                            close()
                        }
                        clipPath(half) { miniature(dark, darkDiff) }
                    }
                }
            }
        }
    }
}

/** This app, very small: rules on the left, names on the right, one button. */
private fun DrawScope.miniature(c: ColorScheme, diff: DiffColors) {
    val w = size.width
    val h = size.height
    val bar = h * 0.055f
    fun box(color: Color, x: Float, y: Float, width: Float, height: Float, radius: Float = height / 2) =
        drawRoundRect(color, Offset(x, y), Size(width, height), CornerRadius(radius))

    drawRect(c.surfaceContainer)
    box(c.primary, w * 0.06f, h * 0.10f, w * 0.27f, h * 0.13f)
    box(c.surfaceBright, w * 0.06f, h * 0.29f, w * 0.27f, h * 0.59f, h * 0.09f)
    for (i in 0..1) box(c.outline, w * 0.10f, h * (0.41f + i * 0.16f), w * (0.17f - i * 0.05f), bar)
    box(c.surfaceBright, w * 0.38f, h * 0.10f, w * 0.56f, h * 0.57f, h * 0.09f)
    for (i in 0..2) {
        val y = h * (0.20f + i * 0.165f)
        box(c.onSurfaceVariant, w * 0.44f, y, w * 0.15f, bar)
        box(diff.addedBg, w * 0.65f, y - bar * 0.7f, w * 0.12f, bar * 2.4f)
        box(c.onSurfaceVariant, w * 0.79f, y, w * 0.09f, bar)
    }
    box(c.primary, w * 0.66f, h * 0.74f, w * 0.28f, h * 0.15f)
}

@Composable
private fun PaletteCards(
    settings: AppSettings,
    systemColors: SystemColors?,
    dark: Boolean,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
) {
    val fromSystem = systemColors != null && settings.useSystemColors
    val isPreset = Palettes.any { it.accent == settings.accent }
    var editing by rememberSaveable { mutableStateOf(false) }
    val showEditor = !fromSystem && (editing || !isPreset)

    val cards = buildList<@Composable (Modifier) -> Unit> {
        if (systemColors != null) add { modifier ->
            val scheme = if (dark) systemColors.dark else systemColors.light
            val swatch = SwatchColors(systemColors.light.primary, scheme.inversePrimary, systemColors.light.primaryContainer)
            PaletteCard(SettingsStrings.SYSTEM_COLORS, swatch, fromSystem, modifier) {
                editing = false
                onChange { it.copy(useSystemColors = true) }
            }
        }
        for (palette in Palettes) add { modifier ->
            val swatch = remember(palette) { swatchFor(palette.accent) }
            PaletteCard(palette.name, swatch, !fromSystem && !showEditor && settings.accent == palette.accent, modifier) {
                editing = false
                onChange { it.copy(accent = palette.accent, useSystemColors = false) }
            }
        }
        add { modifier ->
            PaletteCard(SettingsStrings.CUSTOM, null, showEditor, modifier) {
                editing = true
                onChange { it.copy(useSystemColors = false) }
            }
        }
    }
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in cards.chunked(PALETTE_COLUMNS)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (card in row) card(Modifier.weight(1f))
                repeat(PALETTE_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
    AnimatedVisibility(showEditor, enter = Motion.unfold, exit = Motion.fold) {
        CustomColor(settings.accent) { rgb -> onChange { it.copy(accent = rgb) } }
    }
}

private val HueRing = Brush.sweepGradient(spectrum())

/** A disc in the three tones of the palette, or in all hues when [swatch] is null. */
@Composable
private fun PaletteCard(label: String, swatch: SwatchColors?, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Card(label, selected, onClick, modifier) { hovered ->
        val scale by animateFloatAsState(if (hovered) 1.08f else 1f, Motion.lively())
        Box(Modifier.padding(top = 14.dp, bottom = 2.dp).size(54.dp).scale(scale), contentAlignment = Alignment.Center) {
            val ring = MaterialTheme.colorScheme.surfaceBright
            Canvas(Modifier.matchParentSize()) {
                // Keeps the pale tint apart from the background of the chosen card.
                if (selected) drawCircle(ring, radius = size.minDimension / 2 + 3.dp.toPx())
                if (swatch == null) {
                    drawCircle(HueRing)
                } else {
                    // Each one reaches a little under the next, so no background shows between them.
                    drawArc(swatch.tint, startAngle = 134f, sweepAngle = 92f, useCenter = true)
                    drawArc(swatch.companion, startAngle = 44f, sweepAngle = 91f, useCenter = true)
                    drawArc(swatch.sample, startAngle = 225f, sweepAngle = 180f, useCenter = true)
                }
            }
            AnimatedVisibility(selected, enter = Motion.popIn, exit = Motion.popOut) {
                Box(
                    modifier = Modifier.size(28.dp).clip(CircleShape).background(swatch?.sample ?: MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    val check = if (swatch == null) MaterialTheme.colorScheme.onPrimary else Color.White
                    Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), tint = check)
                }
            }
        }
    }
}

/** A picture with a name below it. */
@Composable
internal fun Card(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    picture: @Composable (hovered: Boolean) -> Unit,
) {
    val shape = LocalUi.current.shapes.card
    val colors = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val background by animateColorAsState(
        when {
            selected -> colors.primaryContainer
            hovered -> lerp(colors.surfaceContainer, colors.primaryContainer, 0.5f)
            else -> colors.surfaceContainer
        },
    )
    Column(
        modifier = modifier
            .clip(shape)
            .background(background)
            .then(if (selected) Modifier.border(2.dp, colors.primary, shape) else Modifier)
            .selectable(selected, interactions, indication = null, role = Role.RadioButton, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        picture(hovered)
        Text(
            text = label,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 7.dp, bottom = 10.dp),
            style = MaterialTheme.typography.titleSmall,
            color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CustomColor(accent: Int, onChange: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    // The hue read back from a rounded color differs slightly; the thumb must not jitter.
    var dragged by remember { mutableStateOf<Float?>(null) }
    val track = remember { Brush.horizontalGradient(spectrum()) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxWidth().height(14.dp).clip(CircleShape).background(track))
            Slider(
                value = dragged ?: hueOf(accent),
                onValueChange = { hue ->
                    val step = (hue / 2).roundToInt() * 2f
                    if (step != dragged) {
                        dragged = step
                        onChange(accentWithHue(accent, step))
                    }
                },
                onValueChangeFinished = { dragged = null },
                valueRange = 0f..360f,
                modifier = Modifier.height(32.dp).semantics { contentDescription = SettingsStrings.HUE },
                // The spectrum behind it is the track.
                colors = SliderDefaults.colors(
                    thumbColor = colors.onSurface,
                    activeTrackColor = Color.Transparent,
                    inactiveTrackColor = Color.Transparent,
                    activeTickColor = Color.Transparent,
                    inactiveTickColor = Color.Transparent,
                ),
            )
        }
        HexField(accent, onChange)
    }
}

@Composable
private fun HexField(rgb: Int, onChange: (Int) -> Unit) {
    fun hex(value: Int) = "#" + value.toString(16).uppercase().padStart(6, '0')
    var focused by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }
    AppTextField(
        value = if (focused) draft else hex(rgb),
        onValueChange = { input ->
            draft = "#" + input.filter { it in '0'..'9' || it.lowercaseChar() in 'a'..'f' }.take(6).uppercase()
            if (draft.length == 7) onChange(draft.drop(1).toInt(16))
        },
        modifier = Modifier.width(90.dp).semantics { contentDescription = SettingsStrings.ACCENT_HEX },
        isError = focused && draft.length != 7,
        onFocusChange = {
            if (it && !focused) draft = hex(rgb)
            focused = it
        },
    )
}

@Composable
private fun FineTuning(settings: AppSettings, usesSystemColors: Boolean, onChange: ((AppSettings) -> AppSettings) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    SettingsGroup(null) {
        Segment(Modifier.clickable(role = Role.Button) { open = !open }) {
            Column(Modifier.weight(1f)) {
                Text(SettingsStrings.FINE_TUNING, style = MaterialTheme.typography.titleSmall)
                if (!open) FieldLabel(SettingsStrings.FINE_TUNING_HINT)
            }
            val turn by animateFloatAsState(if (open) 180f else 0f, Motion.lively())
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = null,
                modifier = Modifier.size(20.dp).rotate(turn),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!open) return@SettingsGroup

        ChoiceSetting(SettingsStrings.ZOOM, null, AppSettings.ZOOM_STEPS, settings.zoomPercent, { "$it%" }) { v ->
            onChange { it.copy(zoomPercent = v) }
        }
        ChoiceSetting(SettingsStrings.DENSITY, null, UiDensity.entries, settings.density, {
            when (it) {
                UiDensity.COMPACT -> "Compact"
                UiDensity.COMFORTABLE -> "Normal"
                UiDensity.SPACIOUS -> "Spacious"
            }
        }) { v -> onChange { it.copy(density = v) } }
        ChoiceSetting(SettingsStrings.CORNERS, null, CornerStyle.entries, settings.corners, {
            when (it) {
                CornerStyle.SQUARE -> "Square"
                CornerStyle.ROUNDED -> "Rounded"
                CornerStyle.ROUND -> "Round"
            }
        }) { v -> onChange { it.copy(corners = v) } }
        // The system supplies complete schemes, which these would not affect.
        if (usesSystemColors) return@SettingsGroup
        if (settings.themeMode != ThemeMode.LIGHT) {
            ChoiceSetting(SettingsStrings.DARK_STYLE, SettingsStrings.DARK_STYLE_HINT, DarkStyle.entries, settings.darkStyle, {
                when (it) {
                    DarkStyle.DIM -> "Dim"
                    DarkStyle.DARK -> "Dark"
                    DarkStyle.BLACK -> "Black"
                }
            }) { v -> onChange { it.copy(darkStyle = v) } }
        }
        ChoiceSetting(SettingsStrings.TINT, null, SurfaceTint.entries, settings.surfaceTint, {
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
}

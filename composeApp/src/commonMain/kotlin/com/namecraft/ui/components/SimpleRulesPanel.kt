package com.namecraft.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.namecraft.i18n.LocalAppStrings
import com.namecraft.model.CaseMode
import com.namecraft.model.InsertPosition
import com.namecraft.model.SimpleConfig

@Composable
fun SimpleRulesPanel(
    config: SimpleConfig,
    onUpdate: ((SimpleConfig) -> SimpleConfig) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalAppStrings.current
    val patternStyle = MaterialTheme.typography.bodySmall.copy(
        fontFamily = FontFamily.Monospace,
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
    )
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        // 1. Find & Replace
        SectionGroup(
            title = s.simpleFindReplace,
            icon = Icons.Rounded.FindReplace,
            trailing = {
                CompactTogglePill(
                    label = s.caseSensitiveShort,
                    checked = config.caseSensitive,
                    onCheckedChange = { checked -> onUpdate { it.copy(caseSensitive = checked) } },
                    height = 24.dp,
                    showCheckmark = false,
                )
            },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CompactTextField(
                    value = config.find,
                    onValueChange = { v -> onUpdate { it.copy(find = v) } },
                    label = s.simpleFindLabel,
                    placeholder = "IMG_",
                    showClearButton = true,
                    textStyle = patternStyle,
                    modifier = Modifier.weight(1f),
                )
                CompactTextField(
                    value = config.replace,
                    onValueChange = { v -> onUpdate { it.copy(replace = v) } },
                    label = s.simpleReplaceLabel,
                    placeholder = "Trip_",
                    showClearButton = true,
                    textStyle = patternStyle,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // 2. Prefix & Suffix
        SectionGroup(
            title = s.simplePrefixSuffix,
            icon = Icons.Rounded.TextFields,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CompactTextField(
                    value = config.prefix,
                    onValueChange = { v -> onUpdate { it.copy(prefix = v) } },
                    label = s.prefixLabel,
                    placeholder = "2026_",
                    showClearButton = true,
                    textStyle = patternStyle,
                    modifier = Modifier.weight(1f),
                )
                CompactTextField(
                    value = config.suffix,
                    onValueChange = { v -> onUpdate { it.copy(suffix = v) } },
                    label = s.suffixLabel,
                    placeholder = "_final",
                    showClearButton = true,
                    textStyle = patternStyle,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // 3. Numbering
        SectionGroup(
            title = s.simpleNumbering,
            icon = Icons.Rounded.FormatListNumbered,
            trailing = {
                Switch(
                    checked = config.numberingEnabled,
                    onCheckedChange = { checked -> onUpdate { it.copy(numberingEnabled = checked) } },
                    modifier = Modifier.scale(0.8f).height(24.dp),
                )
            },
        ) {
            AnimatedVisibility(
                visible = config.numberingEnabled,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CompactTextField(
                            value = config.numberStart.toString(),
                            onValueChange = { v ->
                                val parsed = v.filter { it.isDigit() || it == '-' }.toIntOrNull()
                                if (parsed != null || v.isEmpty()) {
                                    onUpdate { it.copy(numberStart = parsed ?: 1) }
                                }
                            },
                            label = s.numberingStart,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                        CompactTextField(
                            value = config.numberPadding.toString(),
                            onValueChange = { v ->
                                val parsed = v.filter { it.isDigit() }.toIntOrNull()?.coerceIn(1, 10)
                                if (parsed != null) onUpdate { it.copy(numberPadding = parsed) }
                            },
                            label = s.numberingPadding,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                        CompactTextField(
                            value = config.numberSeparator,
                            onValueChange = { v -> onUpdate { it.copy(numberSeparator = v) } },
                            label = s.numberingSeparator,
                            textStyle = patternStyle,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    PillSegmentedControl(
                        options = listOf(InsertPosition.PREFIX, InsertPosition.SUFFIX),
                        selected = config.numberPosition,
                        onSelect = { pos -> onUpdate { it.copy(numberPosition = pos) } },
                        labelOf = { if (it == InsertPosition.PREFIX) s.positionPrefix else s.positionSuffix },
                        modifier = Modifier.fillMaxWidth(),
                        height = 30.dp,
                    )
                }
            }
        }

        // 4. Case & Clean
        SectionGroup(
            title = s.simpleCaseClean,
            icon = Icons.Rounded.Title,
        ) {
            PillSegmentedControl(
                options = listOf<CaseMode?>(null, CaseMode.LOWER, CaseMode.UPPER, CaseMode.TITLE),
                selected = config.caseMode,
                onSelect = { mode -> onUpdate { it.copy(caseMode = mode) } },
                labelOf = { mode ->
                    when (mode) {
                        null -> s.caseNone
                        CaseMode.LOWER -> s.caseLower
                        CaseMode.UPPER -> s.caseUpper
                        CaseMode.TITLE -> s.caseTitle
                        CaseMode.SENTENCE -> s.caseSentence
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                height = 32.dp,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            ) {
                Text(
                    text = s.cleanSpaces,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Switch(
                    checked = config.cleanSpaces,
                    onCheckedChange = { checked -> onUpdate { it.copy(cleanSpaces = checked) } },
                    modifier = Modifier.scale(0.8f).height(24.dp),
                )
            }
        }

        if (!config.isEmpty) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onClear) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = null)
                    Text(
                        text = " ${s.reset}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

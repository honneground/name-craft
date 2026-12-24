package com.namecraft.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.namecraft.i18n.LocalAppStrings
import com.namecraft.model.CaseMode
import com.namecraft.model.InsertPosition
import com.namecraft.model.SimpleConfig

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SimpleRulesPanel(
    config: SimpleConfig,
    onUpdate: ((SimpleConfig) -> SimpleConfig) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalAppStrings.current
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = s.modeSimple,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (!config.isEmpty) {
                TextButton(onClick = onClear) {
                    Icon(Icons.Rounded.ClearAll, contentDescription = null)
                    Text(" ${s.clearRules}")
                }
            }
        }

        // 1. Find & Replace
        SimpleSectionCard(
            title = s.simpleFindReplace,
            icon = Icons.Rounded.FindReplace,
        ) {
            OutlinedTextField(
                value = config.find,
                onValueChange = { v -> onUpdate { it.copy(find = v) } },
                label = { Text(s.simpleFindLabel) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = config.replace,
                onValueChange = { v -> onUpdate { it.copy(replace = v) } },
                label = { Text(s.simpleReplaceLabel) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(s.caseSensitive, style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = config.caseSensitive,
                    onCheckedChange = { checked -> onUpdate { it.copy(caseSensitive = checked) } },
                )
            }
        }

        // 2. Prefix & Suffix
        SimpleSectionCard(
            title = s.simplePrefixSuffix,
            icon = Icons.Rounded.TextFields,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = config.prefix,
                    onValueChange = { v -> onUpdate { it.copy(prefix = v) } },
                    label = { Text(s.prefixLabel) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = config.suffix,
                    onValueChange = { v -> onUpdate { it.copy(suffix = v) } },
                    label = { Text(s.suffixLabel) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // 3. Numbering
        SimpleSectionCard(
            title = s.simpleNumbering,
            icon = Icons.Rounded.FormatListNumbered,
            trailing = {
                Switch(
                    checked = config.numberingEnabled,
                    onCheckedChange = { checked -> onUpdate { it.copy(numberingEnabled = checked) } },
                )
            },
        ) {
            if (config.numberingEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = config.numberStart.toString(),
                        onValueChange = { v ->
                            val parsed = v.filter { it.isDigit() || it == '-' }.toIntOrNull()
                            if (parsed != null || v.isEmpty()) {
                                onUpdate { it.copy(numberStart = parsed ?: 1) }
                            }
                        },
                        label = { Text(s.numberingStart) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = config.numberPadding.toString(),
                        onValueChange = { v ->
                            val parsed = v.filter { it.isDigit() }.toIntOrNull()?.coerceIn(1, 10)
                            if (parsed != null) onUpdate { it.copy(numberPadding = parsed) }
                        },
                        label = { Text(s.numberingPadding) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = config.numberSeparator,
                        onValueChange = { v -> onUpdate { it.copy(numberSeparator = v) } },
                        label = { Text(s.numberingSeparator) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = config.numberPosition == InsertPosition.PREFIX,
                        onClick = { onUpdate { it.copy(numberPosition = InsertPosition.PREFIX) } },
                        label = { Text(s.positionPrefix) },
                    )
                    FilterChip(
                        selected = config.numberPosition == InsertPosition.SUFFIX,
                        onClick = { onUpdate { it.copy(numberPosition = InsertPosition.SUFFIX) } },
                        label = { Text(s.positionSuffix) },
                    )
                }
            }
        }

        // 4. Case & Clean
        SimpleSectionCard(
            title = s.simpleCaseClean,
            icon = Icons.Rounded.Title,
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FilterChip(
                    selected = config.caseMode == null,
                    onClick = { onUpdate { it.copy(caseMode = null) } },
                    label = { Text(s.caseNone) },
                )
                FilterChip(
                    selected = config.caseMode == CaseMode.LOWER,
                    onClick = { onUpdate { it.copy(caseMode = CaseMode.LOWER) } },
                    label = { Text(s.caseLower) },
                )
                FilterChip(
                    selected = config.caseMode == CaseMode.UPPER,
                    onClick = { onUpdate { it.copy(caseMode = CaseMode.UPPER) } },
                    label = { Text(s.caseUpper) },
                )
                FilterChip(
                    selected = config.caseMode == CaseMode.TITLE,
                    onClick = { onUpdate { it.copy(caseMode = CaseMode.TITLE) } },
                    label = { Text(s.caseTitle) },
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(s.cleanSpaces, style = MaterialTheme.typography.bodyMedium)
                Switch(
                    checked = config.cleanSpaces,
                    onCheckedChange = { checked -> onUpdate { it.copy(cleanSpaces = checked) } },
                )
            }
        }
    }
}

@Composable
private fun SimpleSectionCard(
    title: String,
    icon: ImageVector,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                trailing?.invoke()
            }
            content()
        }
    }
}

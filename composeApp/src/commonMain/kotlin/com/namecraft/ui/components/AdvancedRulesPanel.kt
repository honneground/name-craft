package com.namecraft.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.namecraft.i18n.LocalAppStrings
import com.namecraft.model.BracketType
import com.namecraft.model.CaseMode
import com.namecraft.model.CaseRule
import com.namecraft.model.ExtensionMode
import com.namecraft.model.ExtensionRule
import com.namecraft.model.InsertMode
import com.namecraft.model.InsertPosition
import com.namecraft.model.InsertRule
import com.namecraft.model.NumberingRule
import com.namecraft.model.RegexRule
import com.namecraft.model.RemoveMode
import com.namecraft.model.RemoveRule
import com.namecraft.model.RenameRule
import com.namecraft.model.ReplaceRule
import com.namecraft.model.RulePreset
import com.namecraft.model.TrimCleanRule
import com.namecraft.state.RuleKind

private val TEMPLATE_TOKENS = listOf("{parent}", "{mtime}", "{ctime}", "{exif_date}", "{width}x{height}")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdvancedRulesPanel(
    rules: List<RenameRule>,
    presets: List<RulePreset>,
    activePresetId: String?,
    onAddRule: (RuleKind) -> Unit,
    onUpdateRule: (RenameRule) -> Unit,
    onToggleEnabled: (String) -> Unit,
    onToggleCollapsed: (String) -> Unit,
    onMoveRule: (String, Int) -> Unit,
    onRemoveRule: (String) -> Unit,
    onClearRules: () -> Unit,
    onLoadPreset: (String) -> Unit,
    onOpenSavePreset: () -> Unit,
    onOpenRenamePreset: (RulePreset) -> Unit,
    onDeletePreset: (String) -> Unit,
    onOpenImportPresets: () -> Unit,
    onExportPresets: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalAppStrings.current
    var presetMenuExpanded by remember { mutableStateOf(false) }
    val activePreset = presets.firstOrNull { it.id == activePresetId }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Presets toolbar
        OutlinedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box {
                        AssistChip(
                            onClick = { presetMenuExpanded = true },
                            label = { Text(activePreset?.name ?: s.presets) },
                            leadingIcon = {
                                Icon(Icons.Rounded.Bookmark, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                        )
                        DropdownMenu(
                            expanded = presetMenuExpanded,
                            onDismissRequest = { presetMenuExpanded = false },
                        ) {
                            if (presets.isEmpty()) {
                                DropdownMenuItem(
                                    text = { Text(s.presetEmpty) },
                                    onClick = { presetMenuExpanded = false },
                                    enabled = false,
                                )
                            } else {
                                for (preset in presets) {
                                    DropdownMenuItem(
                                        text = { Text(preset.name) },
                                        onClick = {
                                            presetMenuExpanded = false
                                            onLoadPreset(preset.id)
                                        },
                                    )
                                }
                            }
                        }
                    }

                    Row {
                        IconButton(onClick = onOpenSavePreset, enabled = rules.isNotEmpty()) {
                            Icon(Icons.Rounded.Save, contentDescription = s.presetSave)
                        }
                        if (activePreset != null) {
                            IconButton(onClick = { onOpenRenamePreset(activePreset) }) {
                                Icon(Icons.Rounded.Edit, contentDescription = s.presetRename)
                            }
                            IconButton(onClick = { onDeletePreset(activePreset.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = s.presetDelete)
                            }
                        }
                        IconButton(onClick = onOpenImportPresets) {
                            Icon(Icons.Rounded.Upload, contentDescription = s.presetImport)
                        }
                        IconButton(onClick = onExportPresets, enabled = presets.isNotEmpty()) {
                            Icon(Icons.Rounded.Download, contentDescription = s.presetExport)
                        }
                    }
                }
            }
        }

        // Add rule chips
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = s.addRule,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            if (rules.isNotEmpty()) {
                TextButton(onClick = onClearRules) {
                    Icon(Icons.Rounded.ClearAll, contentDescription = null)
                    Text(" ${s.clearRules}")
                }
            }
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val kinds = listOf(
                RuleKind.REPLACE to s.ruleReplace,
                RuleKind.REGEX to s.ruleRegex,
                RuleKind.INSERT to s.ruleInsert,
                RuleKind.REMOVE to s.ruleRemove,
                RuleKind.CASE to s.ruleCase,
                RuleKind.NUMBERING to s.ruleNumbering,
                RuleKind.EXTENSION to s.ruleExtension,
                RuleKind.TRIM_CLEAN to s.ruleTrimClean,
            )
            for ((kind, label) in kinds) {
                AssistChip(
                    onClick = { onAddRule(kind) },
                    label = { Text(label) },
                    leadingIcon = {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                )
            }
        }

        if (rules.isEmpty()) {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.elevatedCardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
            ) {
                Text(
                    text = s.emptyPipelineHint,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(20.dp),
                )
            }
        } else {
            rules.forEachIndexed { index, rule ->
                RuleCard(
                    index = index,
                    totalCount = rules.size,
                    rule = rule,
                    onUpdate = onUpdateRule,
                    onToggleEnabled = { onToggleEnabled(rule.id) },
                    onToggleCollapsed = { onToggleCollapsed(rule.id) },
                    onMoveUp = { onMoveRule(rule.id, -1) },
                    onMoveDown = { onMoveRule(rule.id, 1) },
                    onDelete = { onRemoveRule(rule.id) },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleCard(
    index: Int,
    totalCount: Int,
    rule: RenameRule,
    onUpdate: (RenameRule) -> Unit,
    onToggleEnabled: () -> Unit,
    onToggleCollapsed: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
) {
    val s = LocalAppStrings.current
    val title = when (rule) {
        is ReplaceRule -> s.ruleReplace
        is RegexRule -> s.ruleRegex
        is InsertRule -> s.ruleInsert
        is RemoveRule -> s.ruleRemove
        is CaseRule -> s.ruleCase
        is NumberingRule -> s.ruleNumbering
        is ExtensionRule -> s.ruleExtension
        is TrimCleanRule -> s.ruleTrimClean
    }

    ElevatedCard(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.elevatedCardColors(
            containerColor = if (rule.enabled) {
                MaterialTheme.colorScheme.surfaceContainerLow
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f)
            },
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = if (rule.enabled) 1.dp else 0.dp),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = "${index + 1}. $title",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (rule.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onMoveUp, enabled = index > 0, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.ArrowUpward, contentDescription = s.moveUp, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onMoveDown, enabled = index < totalCount - 1, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.ArrowDownward, contentDescription = s.moveDown, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onToggleCollapsed, modifier = Modifier.size(32.dp)) {
                        Icon(
                            if (rule.collapsed) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                            contentDescription = if (rule.collapsed) s.expand else s.collapse,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Switch(
                        checked = rule.enabled,
                        onCheckedChange = { onToggleEnabled() },
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = s.deleteRule,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            AnimatedVisibility(visible = !rule.collapsed) {
                Column(
                    modifier = Modifier.padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    when (rule) {
                        is ReplaceRule -> ReplaceRuleEditor(rule, onUpdate)
                        is RegexRule -> RegexRuleEditor(rule, onUpdate)
                        is InsertRule -> InsertRuleEditor(rule, onUpdate)
                        is RemoveRule -> RemoveRuleEditor(rule, onUpdate)
                        is CaseRule -> CaseRuleEditor(rule, onUpdate)
                        is NumberingRule -> NumberingRuleEditor(rule, onUpdate)
                        is ExtensionRule -> ExtensionRuleEditor(rule, onUpdate)
                        is TrimCleanRule -> TrimCleanRuleEditor(rule, onUpdate)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReplaceRuleEditor(rule: ReplaceRule, onUpdate: (RenameRule) -> Unit) {
    val s = LocalAppStrings.current
    OutlinedTextField(
        value = rule.find,
        onValueChange = { onUpdate(rule.copy(find = it)) },
        label = { Text(s.simpleFindLabel) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = rule.replace,
        onValueChange = { onUpdate(rule.copy(replace = it)) },
        label = { Text(s.simpleReplaceLabel) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = rule.caseSensitive,
            onClick = { onUpdate(rule.copy(caseSensitive = !rule.caseSensitive)) },
            label = { Text(s.caseSensitive) },
        )
        FilterChip(
            selected = rule.replaceAll,
            onClick = { onUpdate(rule.copy(replaceAll = !rule.replaceAll)) },
            label = { Text(s.replaceAll) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RegexRuleEditor(rule: RegexRule, onUpdate: (RenameRule) -> Unit) {
    val s = LocalAppStrings.current
    val regexError = remember(rule.pattern) {
        if (rule.pattern.isEmpty()) null
        else runCatching { Regex(rule.pattern) }.exceptionOrNull()?.message
    }
    OutlinedTextField(
        value = rule.pattern,
        onValueChange = { onUpdate(rule.copy(pattern = it)) },
        label = { Text(s.regexPattern) },
        isError = regexError != null,
        supportingText = {
            Text(regexError ?: s.regexHint)
        },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedTextField(
        value = rule.replacement,
        onValueChange = { onUpdate(rule.copy(replacement = it)) },
        label = { Text(s.regexReplacement) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = rule.caseSensitive,
            onClick = { onUpdate(rule.copy(caseSensitive = !rule.caseSensitive)) },
            label = { Text(s.caseSensitive) },
        )
        FilterChip(
            selected = rule.replaceAll,
            onClick = { onUpdate(rule.copy(replaceAll = !rule.replaceAll)) },
            label = { Text(s.replaceAll) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InsertRuleEditor(rule: InsertRule, onUpdate: (RenameRule) -> Unit) {
    val s = LocalAppStrings.current
    OutlinedTextField(
        value = rule.text,
        onValueChange = { onUpdate(rule.copy(text = it)) },
        label = { Text(s.insertText) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (token in TEMPLATE_TOKENS) {
            SuggestionChip(
                onClick = { onUpdate(rule.copy(text = rule.text + token)) },
                label = { Text(token, style = MaterialTheme.typography.labelSmall) },
            )
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = rule.mode == InsertMode.PREFIX,
            onClick = { onUpdate(rule.copy(mode = InsertMode.PREFIX)) },
            label = { Text(s.positionPrefix) },
        )
        FilterChip(
            selected = rule.mode == InsertMode.SUFFIX,
            onClick = { onUpdate(rule.copy(mode = InsertMode.SUFFIX)) },
            label = { Text(s.positionSuffix) },
        )
        FilterChip(
            selected = rule.mode == InsertMode.AT_INDEX,
            onClick = { onUpdate(rule.copy(mode = InsertMode.AT_INDEX)) },
            label = { Text(s.insertAtIndex) },
        )
    }
    if (rule.mode == InsertMode.AT_INDEX) {
        OutlinedTextField(
            value = rule.index.toString(),
            onValueChange = { v ->
                val idx = v.filter { it.isDigit() }.toIntOrNull() ?: 0
                onUpdate(rule.copy(index = idx))
            },
            label = { Text(s.insertIndex) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(0.5f),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RemoveRuleEditor(rule: RemoveRule, onUpdate: (RenameRule) -> Unit) {
    val s = LocalAppStrings.current
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        val modes = listOf(
            RemoveMode.FIRST_N to s.removeFirstN,
            RemoveMode.LAST_N to s.removeLastN,
            RemoveMode.RANGE to s.removeRange,
            RemoveMode.WORD to s.removeWord,
            RemoveMode.BRACKETS to s.removeBrackets,
        )
        for ((mode, label) in modes) {
            FilterChip(
                selected = rule.mode == mode,
                onClick = { onUpdate(rule.copy(mode = mode)) },
                label = { Text(label) },
            )
        }
    }
    when (rule.mode) {
        RemoveMode.FIRST_N, RemoveMode.LAST_N -> {
            OutlinedTextField(
                value = rule.count.toString(),
                onValueChange = { v ->
                    val count = v.filter { it.isDigit() }.toIntOrNull() ?: 0
                    onUpdate(rule.copy(count = count))
                },
                label = { Text(s.removeCount) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(0.5f),
            )
        }
        RemoveMode.RANGE -> {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = rule.startIndex.toString(),
                    onValueChange = { v ->
                        onUpdate(rule.copy(startIndex = v.filter { it.isDigit() }.toIntOrNull() ?: 0))
                    },
                    label = { Text(s.removeStart) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = rule.endIndex.toString(),
                    onValueChange = { v ->
                        onUpdate(rule.copy(endIndex = v.filter { it.isDigit() }.toIntOrNull() ?: 0))
                    },
                    label = { Text(s.removeEnd) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
            }
        }
        RemoveMode.WORD -> {
            OutlinedTextField(
                value = rule.word,
                onValueChange = { onUpdate(rule.copy(word = it)) },
                label = { Text(s.removeWordLabel) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            FilterChip(
                selected = rule.caseSensitive,
                onClick = { onUpdate(rule.copy(caseSensitive = !rule.caseSensitive)) },
                label = { Text(s.caseSensitive) },
            )
        }
        RemoveMode.BRACKETS -> {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    BracketType.ALL to s.bracketAll,
                    BracketType.ROUND to s.bracketRound,
                    BracketType.SQUARE to s.bracketSquare,
                    BracketType.CURLY to s.bracketCurly,
                ).forEach { (bt, label) ->
                    FilterChip(
                        selected = rule.bracketType == bt,
                        onClick = { onUpdate(rule.copy(bracketType = bt)) },
                        label = { Text(label) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CaseRuleEditor(rule: CaseRule, onUpdate: (RenameRule) -> Unit) {
    val s = LocalAppStrings.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            CaseMode.LOWER to s.caseLower,
            CaseMode.UPPER to s.caseUpper,
            CaseMode.TITLE to s.caseTitle,
            CaseMode.SENTENCE to s.caseSentence,
        ).forEach { (mode, label) ->
            FilterChip(
                selected = rule.mode == mode,
                onClick = { onUpdate(rule.copy(mode = mode)) },
                label = { Text(label) },
            )
        }
    }
}

@Composable
private fun NumberingRuleEditor(rule: NumberingRule, onUpdate: (RenameRule) -> Unit) {
    val s = LocalAppStrings.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = rule.start.toString(),
            onValueChange = { v ->
                val num = v.filter { it.isDigit() || it == '-' }.toIntOrNull() ?: 1
                onUpdate(rule.copy(start = num))
            },
            label = { Text(s.numberingStart) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            value = rule.step.toString(),
            onValueChange = { v ->
                val num = v.filter { it.isDigit() || it == '-' }.toIntOrNull() ?: 1
                onUpdate(rule.copy(step = num))
            },
            label = { Text(s.numberingStep) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            value = rule.padding.toString(),
            onValueChange = { v ->
                val num = v.filter { it.isDigit() }.toIntOrNull()?.coerceIn(1, 10) ?: 1
                onUpdate(rule.copy(padding = num))
            },
            label = { Text(s.numberingPadding) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
        )
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = rule.separator,
            onValueChange = { onUpdate(rule.copy(separator = it)) },
            label = { Text(s.numberingSeparator) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        FilterChip(
            selected = rule.position == InsertPosition.PREFIX,
            onClick = { onUpdate(rule.copy(position = InsertPosition.PREFIX)) },
            label = { Text(s.positionPrefix) },
        )
        FilterChip(
            selected = rule.position == InsertPosition.SUFFIX,
            onClick = { onUpdate(rule.copy(position = InsertPosition.SUFFIX)) },
            label = { Text(s.positionSuffix) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExtensionRuleEditor(rule: ExtensionRule, onUpdate: (RenameRule) -> Unit) {
    val s = LocalAppStrings.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            ExtensionMode.KEEP to s.extKeep,
            ExtensionMode.LOWER to s.extLower,
            ExtensionMode.UPPER to s.extUpper,
            ExtensionMode.REPLACE to s.extReplace,
        ).forEach { (mode, label) ->
            FilterChip(
                selected = rule.mode == mode,
                onClick = { onUpdate(rule.copy(mode = mode)) },
                label = { Text(label) },
            )
        }
    }
    if (rule.mode == ExtensionMode.REPLACE) {
        OutlinedTextField(
            value = rule.replacement,
            onValueChange = { onUpdate(rule.copy(replacement = it)) },
            label = { Text(s.extNewLabel) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(0.6f),
        )
    }
}

@Composable
private fun TrimCleanRuleEditor(rule: TrimCleanRule, onUpdate: (RenameRule) -> Unit) {
    val s = LocalAppStrings.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(s.trimWhitespace, style = MaterialTheme.typography.bodyMedium)
        Switch(
            checked = rule.trimWhitespace,
            onCheckedChange = { onUpdate(rule.copy(trimWhitespace = it)) },
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(s.collapseSpaces, style = MaterialTheme.typography.bodyMedium)
        Switch(
            checked = rule.collapseSpaces,
            onCheckedChange = { onUpdate(rule.copy(collapseSpaces = it)) },
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(s.removeIllegalChars, style = MaterialTheme.typography.bodyMedium)
        Switch(
            checked = rule.removeIllegalChars,
            onCheckedChange = { onUpdate(rule.copy(removeIllegalChars = it)) },
        )
    }
    if (rule.removeIllegalChars) {
        OutlinedTextField(
            value = rule.illegalReplacement,
            onValueChange = { onUpdate(rule.copy(illegalReplacement = it)) },
            label = { Text(s.illegalReplacement) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(0.5f),
        )
    }
}

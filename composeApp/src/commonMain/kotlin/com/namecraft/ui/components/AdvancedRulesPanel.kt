package com.namecraft.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Compact Presets Bar
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.DropdownList) { presetMenuExpanded = true }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            Icons.Rounded.BookmarkBorder,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = activePreset?.name ?: s.presets,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SmallIconAction(Icons.Rounded.Save, s.presetSave, enabled = rules.isNotEmpty(), onClick = onOpenSavePreset)
                    if (activePreset != null) {
                        SmallIconAction(Icons.Rounded.Edit, s.presetRename, onClick = { onOpenRenamePreset(activePreset) })
                        SmallIconAction(Icons.Rounded.DeleteOutline, s.presetDelete, onClick = { onDeletePreset(activePreset.id) })
                    }
                    SmallIconAction(Icons.Rounded.Upload, s.presetImport, onClick = onOpenImportPresets)
                    SmallIconAction(Icons.Rounded.Download, s.presetExport, enabled = presets.isNotEmpty(), onClick = onExportPresets)
                }
            }
        }

        // Add Rule Pills
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = s.addRule.uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, letterSpacing = 0.6.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (rules.isNotEmpty()) {
                    TextButton(onClick = onClearRules, modifier = Modifier.height(28.dp)) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(14.dp))
                        Text(" ${s.clearRules}", style = MaterialTheme.typography.labelSmall)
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
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(role = Role.Button) { onAddRule(kind) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Add,
                                contentDescription = null,
                                modifier = Modifier.size(13.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
        }

        // Rule Pipeline Cards
        if (rules.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            ) {
                Text(
                    text = s.emptyPipelineHint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(18.dp),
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

@Composable
private fun SmallIconAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(30.dp),
    ) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(16.dp))
    }
}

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
    val summary = ruleSummary(rule)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)),
        shape = RoundedCornerShape(16.dp),
        color = if (rule.enabled) {
            MaterialTheme.colorScheme.surfaceContainerLow
        } else {
            MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.5f)
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (rule.enabled) MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
        ),
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                if (rule.enabled) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerHigh
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "${index + 1}",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                            fontWeight = FontWeight.Bold,
                            color = if (rule.enabled) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.5.sp),
                            fontWeight = FontWeight.SemiBold,
                            color = if (rule.enabled) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                        if (rule.collapsed && summary.isNotEmpty()) {
                            Text(
                                text = summary,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 10.5.sp,
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    SmallIconAction(Icons.Rounded.ArrowUpward, s.moveUp, enabled = index > 0, onClick = onMoveUp)
                    SmallIconAction(Icons.Rounded.ArrowDownward, s.moveDown, enabled = index < totalCount - 1, onClick = onMoveDown)
                    SmallIconAction(
                        if (rule.collapsed) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                        if (rule.collapsed) s.expand else s.collapse,
                        onClick = onToggleCollapsed,
                    )
                    Spacer(Modifier.width(4.dp))
                    Switch(
                        checked = rule.enabled,
                        onCheckedChange = { onToggleEnabled() },
                        modifier = Modifier.scale(0.72f).width(38.dp).height(24.dp),
                    )
                    Spacer(Modifier.width(2.dp))
                    SmallIconAction(Icons.Rounded.DeleteOutline, s.deleteRule, onClick = onDelete)
                }
            }

            AnimatedVisibility(visible = !rule.collapsed) {
                Column(
                    modifier = Modifier.padding(top = 8.dp),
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

private fun ruleSummary(rule: RenameRule): String = when (rule) {
    is ReplaceRule -> if (rule.find.isEmpty()) "" else "\"${rule.find}\" → \"${rule.replace}\""
    is RegexRule -> if (rule.pattern.isEmpty()) "" else "/${rule.pattern}/ → \"${rule.replacement}\""
    is InsertRule -> if (rule.text.isEmpty()) "" else "${rule.mode.name.lowercase()}: \"${rule.text}\""
    is RemoveRule -> when (rule.mode) {
        RemoveMode.FIRST_N -> "first ${rule.count}"
        RemoveMode.LAST_N -> "last ${rule.count}"
        RemoveMode.RANGE -> "[${rule.startIndex}..${rule.endIndex})"
        RemoveMode.WORD -> "\"${rule.word}\""
        RemoveMode.BRACKETS -> rule.bracketType.name.lowercase()
    }
    is CaseRule -> rule.mode.name.lowercase()
    is NumberingRule -> "${rule.position.name.lowercase()} ${rule.start.toString().padStart(rule.padding, '0')}"
    is ExtensionRule -> if (rule.mode == ExtensionMode.REPLACE) ".${rule.replacement}" else rule.mode.name.lowercase()
    is TrimCleanRule -> buildList {
        if (rule.trimWhitespace) add("trim")
        if (rule.collapseSpaces) add("spaces")
        if (rule.removeIllegalChars) add("illegal")
    }.joinToString(", ")
}

@Composable
private fun ReplaceRuleEditor(rule: ReplaceRule, onUpdate: (RenameRule) -> Unit) {
    val s = LocalAppStrings.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CompactTextField(
            value = rule.find,
            onValueChange = { onUpdate(rule.copy(find = it)) },
            label = s.simpleFindLabel,
            showClearButton = true,
            modifier = Modifier.weight(1f),
        )
        CompactTextField(
            value = rule.replace,
            onValueChange = { onUpdate(rule.copy(replace = it)) },
            label = s.simpleReplaceLabel,
            showClearButton = true,
            modifier = Modifier.weight(1f),
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CompactTogglePill(
            label = s.caseSensitive,
            checked = rule.caseSensitive,
            onCheckedChange = { onUpdate(rule.copy(caseSensitive = it)) },
            height = 26.dp,
        )
        CompactTogglePill(
            label = s.replaceAll,
            checked = rule.replaceAll,
            onCheckedChange = { onUpdate(rule.copy(replaceAll = it)) },
            height = 26.dp,
        )
    }
}

@Composable
private fun RegexRuleEditor(rule: RegexRule, onUpdate: (RenameRule) -> Unit) {
    val s = LocalAppStrings.current
    val regexError = remember(rule.pattern) {
        if (rule.pattern.isEmpty()) null
        else runCatching { Regex(rule.pattern) }.exceptionOrNull()?.message
    }
    CompactTextField(
        value = rule.pattern,
        onValueChange = { onUpdate(rule.copy(pattern = it)) },
        label = s.regexPattern,
        placeholder = """(\d{4})-(\d{2})_(.+)""",
        isError = regexError != null,
        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 12.5.sp),
    )
    Text(
        text = regexError ?: s.regexHint,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
        color = if (regexError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
    CompactTextField(
        value = rule.replacement,
        onValueChange = { onUpdate(rule.copy(replacement = it)) },
        label = s.regexReplacement,
        placeholder = "$3_$1$2",
        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 12.5.sp),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CompactTogglePill(
            label = s.caseSensitive,
            checked = rule.caseSensitive,
            onCheckedChange = { onUpdate(rule.copy(caseSensitive = it)) },
            height = 26.dp,
        )
        CompactTogglePill(
            label = s.replaceAll,
            checked = rule.replaceAll,
            onCheckedChange = { onUpdate(rule.copy(replaceAll = it)) },
            height = 26.dp,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InsertRuleEditor(rule: InsertRule, onUpdate: (RenameRule) -> Unit) {
    val s = LocalAppStrings.current
    CompactTextField(
        value = rule.text,
        onValueChange = { onUpdate(rule.copy(text = it)) },
        label = s.insertText,
        placeholder = "{exif_date}_",
        showClearButton = true,
        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 12.5.sp, lineHeight = 18.sp),
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (token in TEMPLATE_TOKENS) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(role = Role.Button) { onUpdate(rule.copy(text = rule.text + token)) },
            ) {
                Text(
                    text = token,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                )
            }
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PillSegmentedControl(
            options = listOf(InsertMode.PREFIX, InsertMode.SUFFIX, InsertMode.AT_INDEX),
            selected = rule.mode,
            onSelect = { onUpdate(rule.copy(mode = it)) },
            labelOf = {
                when (it) {
                    InsertMode.PREFIX -> s.positionPrefix
                    InsertMode.SUFFIX -> s.positionSuffix
                    InsertMode.AT_INDEX -> s.insertAtIndex
                }
            },
            modifier = Modifier.weight(1f),
            height = 30.dp,
        )
        if (rule.mode == InsertMode.AT_INDEX) {
            CompactTextField(
                value = rule.index.toString(),
                onValueChange = { v -> onUpdate(rule.copy(index = v.filter { it.isDigit() }.toIntOrNull() ?: 0)) },
                placeholder = s.insertIndex,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                height = 30.dp,
                modifier = Modifier.width(64.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RemoveRuleEditor(rule: RemoveRule, onUpdate: (RenameRule) -> Unit) {
    val s = LocalAppStrings.current
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(
            RemoveMode.FIRST_N to s.removeFirstN,
            RemoveMode.LAST_N to s.removeLastN,
            RemoveMode.RANGE to s.removeRange,
            RemoveMode.WORD to s.removeWord,
            RemoveMode.BRACKETS to s.removeBrackets,
        ).forEach { (mode, label) ->
            CompactTogglePill(
                label = label,
                checked = rule.mode == mode,
                onCheckedChange = { onUpdate(rule.copy(mode = mode)) },
                height = 26.dp,
                showCheckmark = false,
            )
        }
    }
    when (rule.mode) {
        RemoveMode.FIRST_N, RemoveMode.LAST_N -> {
            CompactTextField(
                value = rule.count.toString(),
                onValueChange = { v -> onUpdate(rule.copy(count = v.filter { it.isDigit() }.toIntOrNull() ?: 0)) },
                label = s.removeCount,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.width(120.dp),
            )
        }
        RemoveMode.RANGE -> {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CompactTextField(
                    value = rule.startIndex.toString(),
                    onValueChange = { v -> onUpdate(rule.copy(startIndex = v.filter { it.isDigit() }.toIntOrNull() ?: 0)) },
                    label = s.removeStart,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
                CompactTextField(
                    value = rule.endIndex.toString(),
                    onValueChange = { v -> onUpdate(rule.copy(endIndex = v.filter { it.isDigit() }.toIntOrNull() ?: 0)) },
                    label = s.removeEnd,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
            }
        }
        RemoveMode.WORD -> {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                CompactTextField(
                    value = rule.word,
                    onValueChange = { onUpdate(rule.copy(word = it)) },
                    label = s.removeWordLabel,
                    showClearButton = true,
                    modifier = Modifier.weight(1f),
                )
                CompactTogglePill(
                    label = s.caseSensitiveShort,
                    checked = rule.caseSensitive,
                    onCheckedChange = { onUpdate(rule.copy(caseSensitive = it)) },
                    height = 36.dp,
                    showCheckmark = false,
                )
            }
        }
        RemoveMode.BRACKETS -> {
            PillSegmentedControl(
                options = listOf(BracketType.ALL, BracketType.ROUND, BracketType.SQUARE, BracketType.CURLY),
                selected = rule.bracketType,
                onSelect = { onUpdate(rule.copy(bracketType = it)) },
                labelOf = {
                    when (it) {
                        BracketType.ALL -> s.bracketAll
                        BracketType.ROUND -> s.bracketRound
                        BracketType.SQUARE -> s.bracketSquare
                        BracketType.CURLY -> s.bracketCurly
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                height = 30.dp,
            )
        }
    }
}

@Composable
private fun CaseRuleEditor(rule: CaseRule, onUpdate: (RenameRule) -> Unit) {
    val s = LocalAppStrings.current
    PillSegmentedControl(
        options = listOf(CaseMode.LOWER, CaseMode.UPPER, CaseMode.TITLE, CaseMode.SENTENCE),
        selected = rule.mode,
        onSelect = { onUpdate(rule.copy(mode = it)) },
        labelOf = {
            when (it) {
                CaseMode.LOWER -> s.caseLower
                CaseMode.UPPER -> s.caseUpper
                CaseMode.TITLE -> s.caseTitle
                CaseMode.SENTENCE -> s.caseSentence
            }
        },
        modifier = Modifier.fillMaxWidth(),
        height = 30.dp,
    )
}

@Composable
private fun NumberingRuleEditor(rule: NumberingRule, onUpdate: (RenameRule) -> Unit) {
    val s = LocalAppStrings.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CompactTextField(
            value = rule.start.toString(),
            onValueChange = { v -> onUpdate(rule.copy(start = v.filter { it.isDigit() || it == '-' }.toIntOrNull() ?: 1)) },
            label = s.numberingStart,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
        )
        CompactTextField(
            value = rule.step.toString(),
            onValueChange = { v -> onUpdate(rule.copy(step = v.filter { it.isDigit() || it == '-' }.toIntOrNull() ?: 1)) },
            label = s.numberingStep,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
        )
        CompactTextField(
            value = rule.padding.toString(),
            onValueChange = { v -> onUpdate(rule.copy(padding = v.filter { it.isDigit() }.toIntOrNull()?.coerceIn(1, 10) ?: 1)) },
            label = s.numberingPadding,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
        )
    }
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CompactTextField(
            value = rule.separator,
            onValueChange = { onUpdate(rule.copy(separator = it)) },
            label = s.numberingSeparator,
            modifier = Modifier.width(88.dp),
        )
        PillSegmentedControl(
            options = listOf(InsertPosition.PREFIX, InsertPosition.SUFFIX),
            selected = rule.position,
            onSelect = { onUpdate(rule.copy(position = it)) },
            labelOf = { if (it == InsertPosition.PREFIX) s.positionPrefix else s.positionSuffix },
            modifier = Modifier.weight(1f),
            height = 36.dp,
        )
    }
}

@Composable
private fun ExtensionRuleEditor(rule: ExtensionRule, onUpdate: (RenameRule) -> Unit) {
    val s = LocalAppStrings.current
    PillSegmentedControl(
        options = listOf(ExtensionMode.KEEP, ExtensionMode.LOWER, ExtensionMode.UPPER, ExtensionMode.REPLACE),
        selected = rule.mode,
        onSelect = { onUpdate(rule.copy(mode = it)) },
        labelOf = {
            when (it) {
                ExtensionMode.KEEP -> s.extKeep
                ExtensionMode.LOWER -> s.extLower
                ExtensionMode.UPPER -> s.extUpper
                ExtensionMode.REPLACE -> s.extReplace
            }
        },
        modifier = Modifier.fillMaxWidth(),
        height = 30.dp,
    )
    if (rule.mode == ExtensionMode.REPLACE) {
        CompactTextField(
            value = rule.replacement,
            onValueChange = { onUpdate(rule.copy(replacement = it)) },
            label = s.extNewLabel,
            placeholder = "webp",
            modifier = Modifier.width(140.dp),
        )
    }
}

@Composable
private fun TrimCleanRuleEditor(rule: TrimCleanRule, onUpdate: (RenameRule) -> Unit) {
    val s = LocalAppStrings.current
    ToggleRow(s.trimWhitespace, rule.trimWhitespace) { onUpdate(rule.copy(trimWhitespace = it)) }
    ToggleRow(s.collapseSpaces, rule.collapseSpaces) { onUpdate(rule.copy(collapseSpaces = it)) }
    ToggleRow(s.removeIllegalChars, rule.removeIllegalChars) { onUpdate(rule.copy(removeIllegalChars = it)) }
    if (rule.removeIllegalChars) {
        CompactTextField(
            value = rule.illegalReplacement,
            onValueChange = { onUpdate(rule.copy(illegalReplacement = it)) },
            label = s.illegalReplacement,
            modifier = Modifier.width(120.dp),
        )
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.scale(0.78f).height(24.dp),
        )
    }
}

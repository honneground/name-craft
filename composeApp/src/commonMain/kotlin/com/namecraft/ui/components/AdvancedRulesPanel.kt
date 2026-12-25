package com.namecraft.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.namecraft.i18n.AppStrings
import com.namecraft.engine.RuleEngine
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
import com.namecraft.state.NameCraftController
import com.namecraft.state.NameCraftUiState
import com.namecraft.state.RuleKind
import com.namecraft.ui.theme.LocalUi

private val TEMPLATE_TOKENS = listOf("{parent}", "{mtime}", "{ctime}", "{exif_date}", "{width}x{height}")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdvancedRulesPanel(
    state: NameCraftUiState,
    controller: NameCraftController,
    modifier: Modifier = Modifier,
) {
    val s = LocalAppStrings.current
    val ui = LocalUi.current
    val rules = state.advancedRules

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = ui.edge, vertical = ui.section),
        verticalArrangement = Arrangement.spacedBy(ui.section),
    ) {
        PresetBar(state, controller)

        Section(s.addRule) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (kind in RuleKind.entries) Choice(s.nameOf(kind), selected = false) { controller.addRule(kind) }
            }
        }

        if (rules.isEmpty()) {
            Text(
                text = s.emptyPipelineHint,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(ui.gap)) {
                rules.forEachIndexed { index, rule ->
                    RuleCard(
                        index = index,
                        totalCount = rules.size,
                        rule = rule,
                        onUpdate = controller::updateRule,
                        onToggleEnabled = { controller.toggleRuleEnabled(rule.id) },
                        onToggleCollapsed = { controller.toggleRuleCollapsed(rule.id) },
                        onMove = { controller.moveRule(rule.id, it) },
                        onDelete = { controller.removeRule(rule.id) },
                    )
                }
            }
            AppButton(s.clearRules, controller::clearCurrentRules, kind = ButtonKind.PLAIN, icon = Icons.Rounded.RestartAlt)
        }
    }
}

private fun AppStrings.nameOf(kind: RuleKind) = when (kind) {
    RuleKind.REPLACE -> ruleReplace
    RuleKind.REGEX -> ruleRegex
    RuleKind.INSERT -> ruleInsert
    RuleKind.REMOVE -> ruleRemove
    RuleKind.CASE -> ruleCase
    RuleKind.NUMBERING -> ruleNumbering
    RuleKind.EXTENSION -> ruleExtension
    RuleKind.TRIM_CLEAN -> ruleTrimClean
}

/** A small button in a wrapping group, highlighted while it is the current choice. */
@Composable
private fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    val ui = LocalUi.current
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .height(ui.control - 4.dp)
            .clip(ui.corner)
            .background(if (selected) colors.primaryContainer else colors.surfaceContainerLowest)
            .border(1.dp, if (selected) colors.primary.copy(alpha = 0.5f) else colors.outline.copy(alpha = 0.6f), ui.corner)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) colors.onPrimaryContainer else colors.onSurface,
        )
    }
}

@Composable
private fun PresetBar(state: NameCraftUiState, controller: NameCraftController) {
    val s = LocalAppStrings.current
    val ui = LocalUi.current
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    var choosing by remember { mutableStateOf(false) }
    var showMore by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<RulePreset?>(null) }
    var deleting by remember { mutableStateOf<RulePreset?>(null) }
    val active = state.presets.firstOrNull { it.id == state.activePresetId }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ui.gap),
    ) {
        Box(Modifier.weight(1f)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(ui.control)
                    .clip(ui.corner)
                    .background(colors.surfaceContainerLowest)
                    .border(1.dp, colors.outline.copy(alpha = 0.7f), ui.corner)
                    .clickable(role = Role.DropdownList) { choosing = true }
                    .padding(start = 10.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = active?.name ?: s.presets,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (active == null) colors.onSurfaceVariant else colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(Icons.Rounded.ExpandMore, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
            }
            DropdownMenu(choosing, onDismissRequest = { choosing = false }) {
                CompositionLocalProvider(LocalDensity provides density) {
                    if (state.presets.isEmpty()) {
                        DropdownMenuItem(text = { Text(s.presetEmpty) }, onClick = {}, enabled = false)
                    }
                    for (preset in state.presets) {
                        DropdownMenuItem(
                            text = { Text(preset.name) },
                            onClick = {
                                choosing = false
                                controller.loadPreset(preset.id)
                            },
                        )
                    }
                }
            }
        }
        IconAction(Icons.Rounded.BookmarkAdd, s.presetSave, { naming = true }, enabled = state.advancedRules.isNotEmpty())
        Box {
            IconAction(Icons.Rounded.MoreVert, s.presets, { showMore = true })
            DropdownMenu(showMore, onDismissRequest = { showMore = false }) {
                CompositionLocalProvider(LocalDensity provides density) {
                    @Composable
                    fun item(label: String, enabled: Boolean = true, action: () -> Unit) = DropdownMenuItem(
                        text = { Text(label) },
                        onClick = {
                            showMore = false
                            action()
                        },
                        enabled = enabled,
                    )
                    item(s.presetRename, active != null) { renaming = active }
                    item(s.presetDelete, active != null) { deleting = active }
                    item(s.presetImport) { importing = true }
                    item(s.presetExport, state.presets.isNotEmpty()) { controller.copyText(controller.exportPresetsJson()) }
                }
            }
        }
    }

    if (naming) {
        PresetNameDialog(
            title = s.presetSave,
            onConfirm = {
                controller.savePreset(it)
                naming = false
            },
            onDismiss = { naming = false },
        )
    }
    renaming?.let { preset ->
        PresetNameDialog(
            title = s.presetRename,
            initialName = preset.name,
            onConfirm = {
                controller.renamePreset(preset.id, it)
                renaming = null
            },
            onDismiss = { renaming = null },
        )
    }
    deleting?.let { preset ->
        PresetDeleteDialog(
            presetName = preset.name,
            onConfirm = {
                controller.deletePreset(preset.id)
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }
    if (importing) {
        PresetJsonImportDialog(
            errorText = state.presetError,
            onImport = { if (controller.importPresetsJson(it).isSuccess) importing = false },
            onDismiss = { importing = false },
        )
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
    onMove: (Int) -> Unit,
    onDelete: () -> Unit,
) {
    val s = LocalAppStrings.current
    val ui = LocalUi.current
    val colors = MaterialTheme.colorScheme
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
    val summary = if (rule.collapsed) ruleSummary(rule) else ""

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ui.corner)
            .background(colors.surfaceContainerLowest)
            .border(1.dp, colors.outlineVariant, ui.corner)
            .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
            .animateContentSize(),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppSwitch(rule.enabled, { onToggleEnabled() }, title)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 6.dp)
                    .clip(ui.cornerSmall)
                    .clickable(
                        onClickLabel = if (rule.collapsed) s.expand else s.collapse,
                        role = Role.Button,
                        onClick = onToggleCollapsed,
                    )
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (rule.enabled) colors.onSurface else colors.onSurfaceVariant,
                    maxLines = 1,
                )
                Text(
                    text = summary,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconAction(Icons.Rounded.KeyboardArrowUp, s.moveUp, { onMove(-1) }, enabled = index > 0, size = 28.dp)
            IconAction(Icons.Rounded.KeyboardArrowDown, s.moveDown, { onMove(1) }, enabled = index < totalCount - 1, size = 28.dp)
            IconAction(Icons.Rounded.Close, s.deleteRule, onDelete, size = 28.dp)
        }
        if (!rule.collapsed) {
            Column(
                modifier = Modifier.padding(top = 4.dp, end = 6.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(ui.gap),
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
    is NumberingRule -> "${rule.position.name.lowercase()} ${RuleEngine.formatNumber(rule.start.toLong(), rule.padding)}"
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
        AppTextField(
            value = rule.find,
            onValueChange = { onUpdate(rule.copy(find = it)) },
            label = s.simpleFindLabel,
            clearable = true,
            modifier = Modifier.weight(1f),
        )
        AppTextField(
            value = rule.replace,
            onValueChange = { onUpdate(rule.copy(replace = it)) },
            label = s.simpleReplaceLabel,
            clearable = true,
            modifier = Modifier.weight(1f),
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CheckOption(
            label = s.matchCase,
            checked = rule.caseSensitive,
            onCheckedChange = { onUpdate(rule.copy(caseSensitive = it)) },
        )
        CheckOption(
            label = s.replaceAll,
            checked = rule.replaceAll,
            onCheckedChange = { onUpdate(rule.copy(replaceAll = it)) },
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
    AppTextField(
        value = rule.pattern,
        onValueChange = { onUpdate(rule.copy(pattern = it)) },
        label = s.regexPattern,
        placeholder = """(\d{4})-(\d{2})_(.+)""",
        isError = regexError != null,
        fontFamily = FontFamily.Monospace,
    )
    if (regexError != null) {
        Text(regexError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    }
    AppTextField(
        value = rule.replacement,
        onValueChange = { onUpdate(rule.copy(replacement = it)) },
        label = s.regexReplacement,
        placeholder = "$3_$1$2",
        fontFamily = FontFamily.Monospace,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        CheckOption(
            label = s.matchCase,
            checked = rule.caseSensitive,
            onCheckedChange = { onUpdate(rule.copy(caseSensitive = it)) },
        )
        CheckOption(
            label = s.replaceAll,
            checked = rule.replaceAll,
            onCheckedChange = { onUpdate(rule.copy(replaceAll = it)) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InsertRuleEditor(rule: InsertRule, onUpdate: (RenameRule) -> Unit) {
    val s = LocalAppStrings.current
    AppTextField(
        value = rule.text,
        onValueChange = { onUpdate(rule.copy(text = it)) },
        label = s.insertText,
        placeholder = "{exif_date}_",
        clearable = true,
        fontFamily = FontFamily.Monospace,
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (token in TEMPLATE_TOKENS) {
            Text(
                text = token,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier
                    .clip(LocalUi.current.cornerSmall)
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .clickable(role = Role.Button) { onUpdate(rule.copy(text = rule.text + token)) }
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            )
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Segmented(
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
        )
        if (rule.mode == InsertMode.AT_INDEX) {
            IntField(
                value = rule.index,
                onValueChange = { onUpdate(rule.copy(index = it)) },
                range = 0..255,
                placeholder = s.insertIndex,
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
            Choice(label, selected = rule.mode == mode) { onUpdate(rule.copy(mode = mode)) }
        }
    }
    when (rule.mode) {
        RemoveMode.FIRST_N, RemoveMode.LAST_N -> {
            IntField(
                value = rule.count,
                onValueChange = { onUpdate(rule.copy(count = it)) },
                range = 0..255,
                label = s.removeCount,
                modifier = Modifier.width(120.dp),
            )
        }
        RemoveMode.RANGE -> {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IntField(
                    value = rule.startIndex,
                    onValueChange = { onUpdate(rule.copy(startIndex = it)) },
                    range = 0..255,
                    label = s.removeStart,
                    modifier = Modifier.weight(1f),
                )
                IntField(
                    value = rule.endIndex,
                    onValueChange = { onUpdate(rule.copy(endIndex = it)) },
                    range = 0..255,
                    label = s.removeEnd,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        RemoveMode.WORD -> {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                AppTextField(
                    value = rule.word,
                    onValueChange = { onUpdate(rule.copy(word = it)) },
                    label = s.removeWordLabel,
                    clearable = true,
                    modifier = Modifier.weight(1f),
                )
                CheckOption(
                    label = s.matchCase,
                    checked = rule.caseSensitive,
                    onCheckedChange = { onUpdate(rule.copy(caseSensitive = it)) },
                )
            }
        }
        RemoveMode.BRACKETS -> {
            Segmented(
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
            )
        }
    }
}

@Composable
private fun CaseRuleEditor(rule: CaseRule, onUpdate: (RenameRule) -> Unit) {
    val s = LocalAppStrings.current
    Segmented(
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
    )
}

@Composable
private fun NumberingRuleEditor(rule: NumberingRule, onUpdate: (RenameRule) -> Unit) {
    val s = LocalAppStrings.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        IntField(
            value = rule.start,
            onValueChange = { onUpdate(rule.copy(start = it)) },
            range = -999_999_999..999_999_999,
            label = s.numberingStart,
            modifier = Modifier.weight(1f),
        )
        IntField(
            value = rule.step,
            onValueChange = { onUpdate(rule.copy(step = it)) },
            range = -9_999..9_999,
            label = s.numberingStep,
            modifier = Modifier.weight(1f),
        )
        IntField(
            value = rule.padding,
            onValueChange = { onUpdate(rule.copy(padding = it)) },
            range = 1..10,
            label = s.numberingPadding,
            modifier = Modifier.weight(1f),
        )
    }
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AppTextField(
            value = rule.separator,
            onValueChange = { onUpdate(rule.copy(separator = it)) },
            label = s.numberingSeparator,
            modifier = Modifier.width(88.dp),
        )
        Segmented(
            options = listOf(InsertPosition.PREFIX, InsertPosition.SUFFIX),
            selected = rule.position,
            onSelect = { onUpdate(rule.copy(position = it)) },
            labelOf = { if (it == InsertPosition.PREFIX) s.positionPrefix else s.positionSuffix },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ExtensionRuleEditor(rule: ExtensionRule, onUpdate: (RenameRule) -> Unit) {
    val s = LocalAppStrings.current
    Segmented(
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
    )
    if (rule.mode == ExtensionMode.REPLACE) {
        AppTextField(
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
    SwitchRow(s.trimWhitespace, rule.trimWhitespace, { onUpdate(rule.copy(trimWhitespace = it)) })
    SwitchRow(s.collapseSpaces, rule.collapseSpaces, { onUpdate(rule.copy(collapseSpaces = it)) })
    SwitchRow(s.removeIllegalChars, rule.removeIllegalChars, { onUpdate(rule.copy(removeIllegalChars = it)) })
    if (rule.removeIllegalChars) {
        AppTextField(
            value = rule.illegalReplacement,
            onValueChange = { onUpdate(rule.copy(illegalReplacement = it)) },
            label = s.illegalReplacement,
            modifier = Modifier.width(120.dp),
        )
    }
}

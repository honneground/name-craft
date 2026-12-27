package com.namecraft.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RestartAlt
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.namecraft.engine.DEFAULT_DATE_FORMAT
import com.namecraft.engine.DateFormatter
import com.namecraft.engine.DateParts
import com.namecraft.engine.NameScript
import com.namecraft.engine.RuleEngine
import com.namecraft.i18n.AppStrings
import com.namecraft.i18n.LocalAppStrings
import com.namecraft.i18n.RuleStrings
import com.namecraft.model.BracketType
import com.namecraft.model.CaseMode
import com.namecraft.model.CaseRule
import com.namecraft.model.CharKind
import com.namecraft.model.ExtensionMode
import com.namecraft.model.ExtensionRule
import com.namecraft.model.InsertMode
import com.namecraft.model.InsertPosition
import com.namecraft.model.InsertRule
import com.namecraft.model.NumberScope
import com.namecraft.model.NumberStyle
import com.namecraft.model.NumberingRule
import com.namecraft.model.PartMode
import com.namecraft.model.PartRule
import com.namecraft.model.ScriptRule
import com.namecraft.model.RegexRule
import com.namecraft.model.RemoveMode
import com.namecraft.model.RemoveRule
import com.namecraft.model.RenameRule
import com.namecraft.model.ReplacePair
import com.namecraft.model.ReplaceRule
import com.namecraft.model.RulePreset
import com.namecraft.model.TrimCleanRule
import com.namecraft.state.NameCraftController
import com.namecraft.state.NameCraftUiState
import com.namecraft.state.RuleKind
import com.namecraft.ui.theme.LocalUi
import com.namecraft.ui.theme.Motion

/** What each token is called on its button. The first ones are the most used. */
private val TEMPLATE_TOKENS = listOf(
    "Number" to "{n:001}",
    "Date taken" to "{exif_date}",
    "Modified" to "{mtime}",
    "Folder" to "{parent}",
    "Current name" to "{name}",
    "Number in folder" to "{folder_n:001}",
    "Created" to "{ctime}",
    "Today" to "{now}",
    "Width" to "{width}",
    "Height" to "{height}",
    "Artist" to "{artist}",
    "Title" to "{title}",
    "Album" to "{album}",
    "Track" to "{track}",
    "Year" to "{year}",
    "Extension" to "{ext}",
    "Folder above" to "{parent:2}",
    "Camera" to "{camera}",
    "Lens" to "{lens}",
    "ISO" to "{iso}",
    "Aperture" to "{aperture}",
    "Exposure" to "{exposure}",
    "Focal length" to "{focal}",
    "Author" to "{author}",
    "CRC32" to "{crc32}",
    "MD5" to "{md5}",
    "SHA-1" to "{sha1}",
    "SHA-256" to "{sha256}",
)
private const val COMMON_TOKENS = 5
private val DATE_FORMATS = listOf("yyyy-MM-dd", "yyyyMMdd", "yyyyMMdd_HHmmss", "yyyy-MM-dd HH.mm", "yyyy")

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
        modifier = modifier.padding(horizontal = ui.edge, vertical = ui.gap),
        verticalArrangement = Arrangement.spacedBy(ui.gap),
    ) {
        PresetBar(state, controller)
        RuleList(state, controller, Modifier.weight(1f))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddRule(controller: NameCraftController) {
    val s = LocalAppStrings.current
    Section(s.addRule) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (kind in RuleKind.entries) Choice(s.nameOf(kind), selected = false) { controller.addRule(kind) }
        }
    }
}

@Composable
private fun RuleList(state: NameCraftUiState, controller: NameCraftController, modifier: Modifier) {
    val s = LocalAppStrings.current
    val ui = LocalUi.current
    val rules = state.advancedRules
    LazyColumn(modifier.clip(ui.shapes.panel), verticalArrangement = Arrangement.spacedBy(ui.gap)) {
        item(key = "add") { AddRule(controller) }
        if (rules.isEmpty()) item(key = "hint") {
            Text(
                text = s.emptyPipelineHint,
                modifier = Modifier.animateItem().padding(horizontal = ui.inset, vertical = ui.gap),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        itemsIndexed(rules, key = { _, rule -> rule.id }) { index, rule ->
            CompositionLocalProvider(LocalInContainer provides true) {
                RuleCard(
                    index = index,
                    totalCount = rules.size,
                    rule = rule,
                    onUpdate = controller::updateRule,
                    onToggleEnabled = { controller.toggleRuleEnabled(rule.id) },
                    onToggleCollapsed = { controller.toggleRuleCollapsed(rule.id) },
                    onMove = { controller.moveRule(rule.id, it) },
                    onDelete = { controller.removeRule(rule.id) },
                    modifier = Modifier.animateItem(placementSpec = Motion.calm()),
                )
            }
        }
        if (rules.isNotEmpty()) item(key = "clear") {
            AppButton(s.clearRules, controller::clearCurrentRules, Modifier.animateItem(), ButtonKind.PLAIN, Icons.Rounded.RestartAlt)
        }
        item(key = "extra") {
            Column(Modifier.animateItem(), verticalArrangement = Arrangement.spacedBy(ui.gap)) { ExtraSteps(state, controller) }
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
    RuleKind.PART -> RuleStrings.PART
    RuleKind.SCRIPT -> RuleStrings.SCRIPT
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
                    .clip(ui.shapes.button(ui.control))
                    .background(wellColor())
                    .clickable(role = Role.DropdownList) { choosing = true }
                    .padding(start = 16.dp, end = 10.dp),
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
            AppMenu(choosing, { choosing = false }) {
                if (state.presets.isEmpty()) {
                    MenuItem(s.presetEmpty, enabled = false) {}
                }
                for (preset in state.presets) {
                    MenuItem(preset.name, Icons.Rounded.Check.takeIf { preset.id == active?.id }) {
                        choosing = false
                        controller.loadPreset(preset.id)
                    }
                }
            }
        }
        IconAction(Icons.Rounded.BookmarkAdd, s.presetSave, { naming = true }, enabled = state.advancedRules.isNotEmpty())
        Box {
            IconAction(Icons.Rounded.MoreVert, s.presets, { showMore = true }, active = showMore)
            AppMenu(showMore, { showMore = false }) {
                @Composable
                fun item(label: String, icon: ImageVector, enabled: Boolean = true, action: () -> Unit) = MenuItem(label, icon, enabled) {
                    showMore = false
                    action()
                }
                item(s.presetRename, Icons.Rounded.Edit, active != null) { renaming = active }
                item(s.presetDelete, Icons.Rounded.Delete, active != null) { deleting = active }
                item(s.presetImport, Icons.Rounded.ContentPaste) { importing = true }
                item(s.presetExport, Icons.Rounded.ContentCopy, state.presets.isNotEmpty()) { controller.copyText(controller.exportPresetsJson()) }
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
    modifier: Modifier = Modifier,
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
        is PartRule -> RuleStrings.PART
        is ScriptRule -> RuleStrings.SCRIPT
    }
    val summary = if (rule.collapsed) ruleSummary(rule) else ""

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(ui.shapes.panel)
            .background(colors.surfaceBright)
            .animateContentSize()
            .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppSwitch(rule.enabled, { onToggleEnabled() }, title)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 6.dp)
                    .clip(ui.shapes.inner)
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
                modifier = Modifier.padding(top = 6.dp, end = 4.dp, bottom = 8.dp),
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
                    is PartRule -> PartRuleEditor(rule, onUpdate)
                    is ScriptRule -> ScriptRuleEditor(rule, onUpdate)
                }
            }
        }
    }
}

private fun ruleSummary(rule: RenameRule): String = when (rule) {
    is ReplaceRule -> rule.pairs.filter { it.find.isNotEmpty() }.joinToString(", ") { "\"${it.find}\" → \"${it.replace}\"" }
    is RegexRule -> if (rule.pattern.isEmpty()) "" else "/${rule.pattern}/ → \"${rule.replacement}\""
    is InsertRule -> if (rule.text.isEmpty()) "" else "${rule.mode.name.lowercase()}: \"${rule.text}\""
    is RemoveRule -> when (rule.mode) {
        RemoveMode.FIRST_N -> "first ${rule.count}"
        RemoveMode.LAST_N -> "last ${rule.count}"
        RemoveMode.RANGE -> "[${rule.startIndex}..${rule.endIndex})"
        RemoveMode.WORD -> "\"${rule.word}\""
        RemoveMode.BRACKETS -> rule.bracketType.name.lowercase()
        RemoveMode.ALL -> "everything"
        RemoveMode.CHARACTERS -> (rule.kinds.map(::nameOf) + rule.chars).filter { it.isNotEmpty() }.joinToString(", ")
        RemoveMode.BEFORE -> "before \"${rule.word}\""
        RemoveMode.AFTER -> "after \"${rule.word}\""
    }
    is CaseRule -> rule.mode.name.lowercase()
    is NumberingRule -> {
        val position = if (rule.position == InsertPosition.AT_INDEX) "at ${rule.index}" else rule.position.name.lowercase()
        "$position ${RuleEngine.formatNumber(rule.start.toLong(), rule.padding, rule.style)}"
    }
    is ExtensionRule -> if (rule.mode == ExtensionMode.REPLACE) ".${rule.replacement}" else rule.mode.name.lowercase()
    is TrimCleanRule -> buildList {
        if (rule.trimWhitespace) add("trim")
        if (rule.collapseSpaces) add("spaces")
        if (rule.removeAccents) add("accents")
        if (rule.removeIllegalChars) add("illegal")
    }.joinToString(", ")
    is ScriptRule -> rule.source.trim().substringBefore('\n')
    is PartRule -> when (rule.mode) {
        PartMode.WHOLE -> RuleStrings.PART_WHOLE.lowercase()
        PartMode.POSITIONS -> "${rule.start} to ${if (rule.end == 0) "end" else "${rule.end}"}"
        PartMode.BETWEEN -> "\"${rule.after}\" … \"${rule.before}\""
    }
}

private fun nameOf(kind: CharKind) = when (kind) {
    CharKind.DIGITS -> RuleStrings.DIGITS
    CharKind.LETTERS -> RuleStrings.LETTERS
    CharKind.SYMBOLS -> RuleStrings.SYMBOLS
    CharKind.NOT_ENGLISH -> RuleStrings.NOT_ENGLISH
}

@Composable
private fun ReplaceRuleEditor(rule: ReplaceRule, onUpdate: (RenameRule) -> Unit) {
    val s = LocalAppStrings.current
    rule.pairs.forEachIndexed { index, pair ->
        fun update(changed: ReplacePair) = onUpdate(
            if (index == 0) rule.copy(find = changed.find, replace = changed.replace)
            else rule.copy(more = rule.more.toMutableList().apply { set(index - 1, changed) }),
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppTextField(
                value = pair.find,
                onValueChange = { update(pair.copy(find = it)) },
                label = s.simpleFindLabel.takeIf { index == 0 },
                placeholder = if (index == 0) "" else s.simpleFindLabel,
                clearable = index == 0,
                modifier = Modifier.weight(1f),
            )
            AppTextField(
                value = pair.replace,
                onValueChange = { update(pair.copy(replace = it)) },
                label = s.simpleReplaceLabel.takeIf { index == 0 },
                placeholder = if (index == 0) "" else s.simpleReplaceLabel,
                clearable = index == 0,
                modifier = Modifier.weight(1f),
            )
            if (index > 0) IconAction(
                Icons.Rounded.Close, RuleStrings.REMOVE_PAIR,
                { onUpdate(rule.copy(more = rule.more.filterIndexed { i, _ -> i != index - 1 })) },
                size = 28.dp,
            )
        }
    }
    AppButton(RuleStrings.ADD_PAIR, { onUpdate(rule.copy(more = rule.more + ReplacePair())) }, kind = ButtonKind.PLAIN, icon = Icons.Rounded.Add)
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
private fun ScriptRuleEditor(rule: ScriptRule, onUpdate: (RenameRule) -> Unit) {
    val error = remember(rule.source) { NameScript(rule.source).error }
    HintText(RuleStrings.SCRIPT_HINT)
    AppTextField(
        value = rule.source,
        onValueChange = { onUpdate(rule.copy(source = it)) },
        placeholder = """return n + "_" + name.trim()""",
        singleLine = false,
        minLines = 3,
        isError = error != null,
        fontFamily = FontFamily.Monospace,
    )
    if (error != null) Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
    HintText(RuleStrings.SCRIPT_LIMITS)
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
    var showAll by remember { mutableStateOf(false) }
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
        for ((label, token) in if (showAll) TEMPLATE_TOKENS else TEMPLATE_TOKENS.take(COMMON_TOKENS)) {
            Chip(label) { onUpdate(rule.copy(text = rule.text + token)) }
        }
        if (!showAll) Chip(s.moreTokens) { showAll = true }
    }
    if (RuleEngine.hasDate(rule.text)) {
        AppTextField(
            value = rule.dateFormat,
            onValueChange = { onUpdate(rule.copy(dateFormat = it)) },
            label = s.dateFormat,
            placeholder = DEFAULT_DATE_FORMAT,
            fontFamily = FontFamily.Monospace,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val example = DateParts(2026, 7, 4, 10, 15, 30)
            for (format in DATE_FORMATS) Chip(DateFormatter.format(example, format)) { onUpdate(rule.copy(dateFormat = format)) }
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

/** A small button that fills something in. */
@Composable
internal fun Chip(label: String, onClick: () -> Unit) = Text(
    text = label,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSecondaryContainer,
    modifier = Modifier
        .clip(CircleShape)
        .background(MaterialTheme.colorScheme.secondaryContainer)
        .clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 9.dp, vertical = 4.dp),
)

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
            RemoveMode.CHARACTERS to RuleStrings.CHARACTERS,
            RemoveMode.BEFORE to RuleStrings.BEFORE,
            RemoveMode.AFTER to RuleStrings.AFTER,
            RemoveMode.ALL to s.removeEverything,
        ).forEach { (mode, label) ->
            Choice(label, selected = rule.mode == mode) { onUpdate(rule.copy(mode = mode)) }
        }
    }
    when (rule.mode) {
        RemoveMode.ALL -> Unit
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
                    range = -255..255,
                    label = s.removeStart,
                    modifier = Modifier.weight(1f),
                )
                IntField(
                    value = rule.endIndex,
                    onValueChange = { onUpdate(rule.copy(endIndex = it)) },
                    range = -255..255,
                    label = s.removeEnd,
                    modifier = Modifier.weight(1f),
                )
            }
            HintText(RuleStrings.RANGE_HINT)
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
        RemoveMode.BEFORE, RemoveMode.AFTER -> {
            AppTextField(
                value = rule.word,
                onValueChange = { onUpdate(rule.copy(word = it)) },
                label = RuleStrings.TEXT,
                clearable = true,
            )
            Options {
                CheckOption(RuleStrings.WITH_TEXT, rule.removesWord, { onUpdate(rule.copy(removesWord = it)) })
                CheckOption(RuleStrings.LAST_MATCH, rule.lastMatch, { onUpdate(rule.copy(lastMatch = it)) })
                CheckOption(s.matchCase, rule.caseSensitive, { onUpdate(rule.copy(caseSensitive = it)) })
            }
        }
        RemoveMode.CHARACTERS -> {
            Options {
                for (kind in CharKind.entries) CheckOption(nameOf(kind), kind in rule.kinds, {
                    onUpdate(rule.copy(kinds = if (it) rule.kinds + kind else rule.kinds - kind))
                })
            }
            AppTextField(
                value = rule.chars,
                onValueChange = { onUpdate(rule.copy(chars = it)) },
                label = RuleStrings.THESE,
                placeholder = "#%&",
                clearable = true,
            )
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
    AppTextField(
        value = rule.exceptions,
        onValueChange = { onUpdate(rule.copy(exceptions = it)) },
        label = RuleStrings.EXCEPTIONS,
        placeholder = RuleStrings.EXCEPTIONS_EXAMPLE,
        clearable = true,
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
            options = InsertPosition.entries,
            selected = rule.position,
            onSelect = { onUpdate(rule.copy(position = it)) },
            labelOf = {
                when (it) {
                    InsertPosition.PREFIX -> s.positionPrefix
                    InsertPosition.SUFFIX -> s.positionSuffix
                    InsertPosition.AT_INDEX -> s.insertAtIndex
                }
            },
            modifier = Modifier.weight(1f),
        )
        if (rule.position == InsertPosition.AT_INDEX) {
            IntField(
                value = rule.index,
                onValueChange = { onUpdate(rule.copy(index = it)) },
                range = 0..255,
                placeholder = s.insertIndex,
                modifier = Modifier.width(56.dp),
            )
        }
    }
    Segmented(
        options = NumberStyle.entries,
        selected = rule.style,
        onSelect = { onUpdate(rule.copy(style = it)) },
        labelOf = {
            when (it) {
                NumberStyle.DIGITS -> "1, 2, 3"
                NumberStyle.LETTERS -> "a, b, c"
                NumberStyle.CAPITALS -> "A, B, C"
                NumberStyle.ROMAN -> "I, II, III"
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
    CheckOption(
        label = s.numberPerFolder,
        checked = rule.scope == NumberScope.EACH_FOLDER,
        onCheckedChange = { onUpdate(rule.copy(scope = if (it) NumberScope.EACH_FOLDER else NumberScope.ALL)) },
    )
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
    SwitchRow(RuleStrings.ACCENTS, rule.removeAccents, { onUpdate(rule.copy(removeAccents = it)) })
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

/** Several switches that do not fit in one line everywhere. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Options(content: @Composable () -> Unit) = FlowRow(
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
) { content() }

@Composable
private fun PartRuleEditor(rule: PartRule, onUpdate: (RenameRule) -> Unit) {
    val s = LocalAppStrings.current
    Segmented(
        options = PartMode.entries,
        selected = rule.mode,
        onSelect = { onUpdate(rule.copy(mode = it)) },
        labelOf = {
            when (it) {
                PartMode.POSITIONS -> RuleStrings.PART_POSITIONS
                PartMode.BETWEEN -> RuleStrings.PART_BETWEEN
                PartMode.WHOLE -> RuleStrings.PART_WHOLE
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
    when (rule.mode) {
        PartMode.POSITIONS -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IntField(rule.start, { onUpdate(rule.copy(start = it)) }, -255..255, Modifier.weight(1f), s.removeStart)
            IntField(rule.end, { onUpdate(rule.copy(end = it)) }, -255..255, Modifier.weight(1f), s.removeEnd)
        }
        PartMode.BETWEEN -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppTextField(rule.after, { onUpdate(rule.copy(after = it)) }, Modifier.weight(1f), label = RuleStrings.PART_AFTER, placeholder = "(")
            AppTextField(rule.before, { onUpdate(rule.copy(before = it)) }, Modifier.weight(1f), label = RuleStrings.PART_BEFORE, placeholder = ")")
        }
        PartMode.WHOLE -> {}
    }
    HintText(
        when (rule.mode) {
            PartMode.POSITIONS -> RuleStrings.PART_HINT + " " + RuleStrings.PART_POSITION_HINT
            PartMode.BETWEEN -> RuleStrings.PART_HINT + " " + RuleStrings.PART_BETWEEN_HINT
            PartMode.WHOLE -> RuleStrings.PART_WHOLE_HINT
        },
    )
}

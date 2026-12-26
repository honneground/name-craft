package com.namecraft.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.TextFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.namecraft.i18n.LocalAppStrings
import com.namecraft.model.CaseMode
import com.namecraft.model.InsertPosition
import com.namecraft.model.SimpleConfig
import com.namecraft.ui.theme.LocalUi
import com.namecraft.ui.theme.Motion

@Composable
fun SimpleRulesPanel(
    config: SimpleConfig,
    onUpdate: ((SimpleConfig) -> SimpleConfig) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    extraSteps: @Composable () -> Unit = {},
) {
    val s = LocalAppStrings.current
    val ui = LocalUi.current
    Column(
        modifier = modifier
            .padding(horizontal = ui.edge, vertical = ui.gap)
            // Scrolls out of sight behind the same round corners as the containers in it.
            .clip(ui.shapes.panel)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(ui.gap),
    ) {
        Section(s.simpleNewName, icon = Icons.Rounded.DriveFileRenameOutline) {
            AppTextField(
                value = config.newName,
                onValueChange = { v -> onUpdate { it.copy(newName = v) } },
                placeholder = s.simpleNewNameHint,
                clearable = true,
                isName = true,
            )
        }
        Section(s.simpleFindReplace, icon = Icons.Rounded.FindReplace) {
            NameField(s.simpleFindLabel, config.find) { v -> onUpdate { it.copy(find = v) } }
            NameField(s.simpleReplaceLabel, config.replace) { v -> onUpdate { it.copy(replace = v) } }
            CheckOption(s.matchCase, config.caseSensitive, { v -> onUpdate { it.copy(caseSensitive = v) } })
        }
        Section(s.simplePrefixSuffix, icon = Icons.Rounded.TextFields) {
            Row(horizontalArrangement = Arrangement.spacedBy(ui.gap)) {
                NameField(s.prefixLabel, config.prefix, Modifier.weight(1f)) { v -> onUpdate { it.copy(prefix = v) } }
                NameField(s.suffixLabel, config.suffix, Modifier.weight(1f)) { v -> onUpdate { it.copy(suffix = v) } }
            }
        }
        Section(
            title = s.simpleNumbering,
            icon = Icons.Rounded.FormatListNumbered,
            trailing = {
                AppSwitch(config.numberingEnabled, { v -> onUpdate { it.copy(numberingEnabled = v) } }, s.simpleNumbering)
            },
        ) {
            if (config.numberingEnabled) {
                Row(horizontalArrangement = Arrangement.spacedBy(ui.gap)) {
                    IntField(
                        value = config.numberStart,
                        onValueChange = { n -> onUpdate { it.copy(numberStart = n) } },
                        range = -999_999_999..999_999_999,
                        label = s.numberingStart,
                        modifier = Modifier.weight(1f),
                    )
                    IntField(
                        value = config.numberPadding,
                        onValueChange = { n -> onUpdate { it.copy(numberPadding = n) } },
                        range = 1..10,
                        label = s.numberingPadding,
                        modifier = Modifier.weight(1f),
                    )
                    NameField(s.numberingSeparator, config.numberSeparator, Modifier.weight(1f), clearable = false) { v ->
                        onUpdate { it.copy(numberSeparator = v) }
                    }
                }
                Segmented(
                    options = listOf(InsertPosition.PREFIX, InsertPosition.SUFFIX),
                    selected = config.numberPosition,
                    onSelect = { pos -> onUpdate { it.copy(numberPosition = pos) } },
                    labelOf = { if (it == InsertPosition.PREFIX) s.prefixLabel else s.suffixLabel },
                    modifier = Modifier.fillMaxWidth(),
                )
                CheckOption(s.numberPerFolder, config.numberPerFolder, { v -> onUpdate { it.copy(numberPerFolder = v) } })
            }
        }
        Section(s.simpleCaseClean, icon = Icons.Rounded.TextFormat) {
            Segmented(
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
            )
            CheckOption(s.cleanSpaces, config.cleanSpaces, { v -> onUpdate { it.copy(cleanSpaces = v) } })
        }
        extraSteps()
        AnimatedVisibility(!config.isEmpty, enter = Motion.unfold, exit = Motion.fold) {
            AppButton(s.reset, onClear, kind = ButtonKind.PLAIN, icon = Icons.Rounded.RestartAlt)
        }
    }
}

@Composable
private fun NameField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    clearable: Boolean = true,
    onValueChange: (String) -> Unit,
) = AppTextField(
    value = value,
    onValueChange = onValueChange,
    modifier = modifier,
    label = label,
    clearable = clearable,
    isName = true,
)

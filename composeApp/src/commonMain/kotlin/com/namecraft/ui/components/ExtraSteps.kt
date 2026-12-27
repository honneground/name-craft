package com.namecraft.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.namecraft.engine.ChangePlanner
import com.namecraft.i18n.BatchStrings
import com.namecraft.model.FolderPlan
import com.namecraft.model.TimeSource
import com.namecraft.model.Transfer
import com.namecraft.model.TransferMode
import com.namecraft.state.NameCraftController
import com.namecraft.state.NameCraftUiState
import com.namecraft.ui.theme.LocalUi

/** What else happens to the items, for those who switched the advanced features on. */
@Composable
internal fun ExtraSteps(state: NameCraftUiState, controller: NameCraftController) {
    if (state.platformInfo.canTransfer && state.settings.allowTransfer) TransferStep(state, controller)
    if (state.platformInfo.canChangeFiles && state.settings.allowFileChanges) ChangeStep(state, controller)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TransferStep(state: NameCraftUiState, controller: NameCraftController) {
    val transfer = state.transfer
    Section(BatchStrings.TRANSFER, icon = Icons.AutoMirrored.Rounded.DriveFileMove) {
        if (!state.canTransfer) return@Section HintText(BatchStrings.SAMPLES_STAY)
        val mode = transfer.mode.takeIf { it in state.transferModes } ?: TransferMode.NONE
        Segmented(
            options = state.transferModes,
            selected = mode,
            onSelect = controller::setTransferMode,
            labelOf = {
                when (it) {
                    TransferMode.NONE -> BatchStrings.STAY
                    TransferMode.COPY -> BatchStrings.COPY
                    TransferMode.MOVE -> BatchStrings.MOVE
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        if (!state.canMoveAway) HintText(BatchStrings.ONLY_COPIES)
        if (mode == TransferMode.NONE) return@Section
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(LocalUi.current.gap)) {
            Column(Modifier.weight(1f)) {
                FieldLabel(BatchStrings.DESTINATION)
                Text(
                    text = transfer.destination?.label ?: "–",
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            AppButton(BatchStrings.CHOOSE, { controller.pickDestination() })
        }
        if (state.canMoveAway && state.rootRef != null && transfer.destination?.openedAs != state.rootRef) {
            Chip(BatchStrings.THIS_FOLDER) { controller.pickDestination(opened = true) }
        }
        FieldLabel(BatchStrings.FOLDERS)
        Segmented(
            options = FolderPlan.entries,
            selected = transfer.folders,
            onSelect = controller::setFolderPlan,
            labelOf = {
                when (it) {
                    FolderPlan.NONE -> BatchStrings.FOLDERS_NONE
                    FolderPlan.KEEP -> BatchStrings.FOLDERS_KEEP
                    FolderPlan.TEMPLATE -> BatchStrings.FOLDERS_NEW
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        when (transfer.folders) {
            FolderPlan.NONE -> HintText(BatchStrings.FOLDERS_NONE_HINT)
            FolderPlan.KEEP -> if (!state.includeSubfolders) HintText(BatchStrings.FOLDERS_KEEP_HINT)
            FolderPlan.TEMPLATE -> {
                AppTextField(
                    value = transfer.template,
                    onValueChange = controller::setFolderTemplate,
                    label = BatchStrings.TEMPLATE,
                    placeholder = Transfer.DEFAULT_TEMPLATE,
                    fontFamily = FontFamily.Monospace,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for ((label, template) in BatchStrings.TEMPLATES) Chip(label) { controller.setFolderTemplate(template) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChangeStep(state: NameCraftUiState, controller: NameCraftController) {
    val changes = state.fileChanges
    val ui = LocalUi.current
    Section(BatchStrings.CHANGES, icon = Icons.Rounded.Event) {
        if (state.hasSamples) return@Section HintText(BatchStrings.SAMPLES_STAY)
        FieldLabel(BatchStrings.TIME)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (source in TimeSource.entries) {
                val label = when (source) {
                    TimeSource.KEEP -> BatchStrings.TIME_KEEP
                    TimeSource.TAKEN -> BatchStrings.TIME_TAKEN
                    TimeSource.NAME -> BatchStrings.TIME_NAME
                    TimeSource.FIXED -> BatchStrings.TIME_FIXED
                    TimeSource.SHIFT -> BatchStrings.TIME_SHIFT
                }
                Choice(label, changes.time == source) { controller.updateFileChanges { it.copy(time = source) } }
            }
        }
        when (changes.time) {
            TimeSource.FIXED -> AppTextField(
                value = changes.fixedTime,
                onValueChange = { text -> controller.updateFileChanges { it.copy(fixedTime = text) } },
                label = BatchStrings.FIXED_LABEL,
                placeholder = "2026-07-04 10:15",
                isError = changes.fixedTime.isNotBlank() && ChangePlanner.parseInput(changes.fixedTime) == null,
            )
            TimeSource.SHIFT -> Row(horizontalArrangement = Arrangement.spacedBy(ui.gap)) {
                IntField(
                    value = changes.shiftHours,
                    onValueChange = { n -> controller.updateFileChanges { it.copy(shiftHours = n) } },
                    range = -999_999..999_999,
                    label = BatchStrings.HOURS,
                    modifier = Modifier.weight(1f),
                )
                IntField(
                    value = changes.shiftMinutes,
                    onValueChange = { n -> controller.updateFileChanges { it.copy(shiftMinutes = n) } },
                    range = -999_999..999_999,
                    label = BatchStrings.MINUTES,
                    modifier = Modifier.weight(1f),
                )
            }
            else -> Unit
        }
        val isWindows = state.platformInfo.canChangeWindowsAttributes
        if (isWindows && changes.time != TimeSource.KEEP) {
            CheckOption(BatchStrings.ALSO_CREATED, changes.alsoCreated, { on -> controller.updateFileChanges { it.copy(alsoCreated = on) } })
        }
        Attribute(BatchStrings.READ_ONLY, changes.readOnly) { v -> controller.updateFileChanges { it.copy(readOnly = v) } }
        if (isWindows) Attribute(BatchStrings.HIDDEN, changes.hidden) { v -> controller.updateFileChanges { it.copy(hidden = v) } }
    }
}

@Composable
private fun Attribute(label: String, value: Boolean?, onChange: (Boolean?) -> Unit) {
    FieldLabel(label)
    Segmented(
        options = listOf(null, true, false),
        selected = value,
        onSelect = onChange,
        labelOf = {
            when (it) {
                null -> BatchStrings.KEEP
                true -> BatchStrings.ON
                false -> BatchStrings.OFF
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

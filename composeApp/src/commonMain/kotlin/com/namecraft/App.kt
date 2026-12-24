package com.namecraft

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.namecraft.i18n.LocalAppStrings
import com.namecraft.i18n.resolveStrings
import com.namecraft.model.EditorMode
import com.namecraft.model.RenameTarget
import com.namecraft.model.RulePreset
import com.namecraft.platform.createPlatformFileSystem
import com.namecraft.platform.createPlatformStorage
import com.namecraft.state.NameCraftController
import com.namecraft.state.NameCraftUiState
import com.namecraft.ui.components.ActivityLogDialog
import com.namecraft.ui.components.AdvancedRulesPanel
import com.namecraft.ui.components.PresetJsonImportDialog
import com.namecraft.ui.components.PresetNameDialog
import com.namecraft.ui.components.PreviewPane
import com.namecraft.ui.components.SettingsDialog
import com.namecraft.ui.components.SimpleRulesPanel
import com.namecraft.ui.theme.NameCraftTheme

@Composable
fun rememberNameCraftController(): NameCraftController {
    val scope = rememberCoroutineScope()
    return remember {
        NameCraftController(
            scope = scope,
            fileSystem = createPlatformFileSystem(),
            storage = createPlatformStorage(),
        )
    }
}

@Composable
fun App(
    controller: NameCraftController = rememberNameCraftController(),
    dynamicLightColorScheme: ColorScheme? = null,
    dynamicDarkColorScheme: ColorScheme? = null,
) {
    val state by controller.state.collectAsState()
    val strings = remember(state.language, controller.systemIsChinese) {
        resolveStrings(state.language, controller.systemIsChinese)
    }
    val snackbarHostState = remember { SnackbarHostState() }

    var showActivityLog by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showSavePreset by remember { mutableStateOf(false) }
    var presetToRename by remember { mutableStateOf<RulePreset?>(null) }
    var showImportPresets by remember { mutableStateOf(false) }
    var compactTab by remember { mutableStateOf(0) }

    LaunchedEffect(state.statusBanner) {
        val msg = state.statusBanner
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            controller.dismissBanner()
        }
    }

    CompositionLocalProvider(LocalAppStrings provides strings) {
        NameCraftTheme(
            themeMode = state.themeMode,
            dynamicLightColorScheme = dynamicLightColorScheme,
            dynamicDarkColorScheme = dynamicDarkColorScheme,
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                val isWide = maxWidth >= 840.dp

                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    topBar = {
                        NameCraftTopBar(
                            editorMode = state.editorMode,
                            onModeChange = controller::setEditorMode,
                            logCount = state.activityLog.size,
                            onOpenLog = { showActivityLog = true },
                            onOpenSettings = { showSettings = true },
                            isCompact = !isWide,
                        )
                    },
                    bottomBar = {
                        if (!isWide) {
                            NavigationBar {
                                NavigationBarItem(
                                    selected = compactTab == 0,
                                    onClick = { compactTab = 0 },
                                    icon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                                    label = { Text(strings.tabRules) },
                                )
                                NavigationBarItem(
                                    selected = compactTab == 1,
                                    onClick = { compactTab = 1 },
                                    icon = {
                                        BadgedBox(
                                            badge = {
                                                if (state.summary.blockingCount > 0) {
                                                    Badge { Text("${state.summary.blockingCount}") }
                                                } else if (state.summary.changedCount > 0) {
                                                    Badge(containerColor = MaterialTheme.colorScheme.primary) {
                                                        Text("${state.summary.changedCount}")
                                                    }
                                                }
                                            }
                                        ) {
                                            Icon(Icons.Rounded.Preview, contentDescription = null)
                                        }
                                    },
                                    label = { Text(strings.tabPreview) },
                                )
                            }
                        }
                    },
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        SourceAndScopeBar(
                            state = state,
                            onOpenFolder = controller::openFolder,
                            onAddFiles = controller::addFiles,
                            onResetDemo = controller::resetDemo,
                            onFilterChange = controller::setFilterQuery,
                            onTargetChange = controller::setTarget,
                            onToggleSubfolders = controller::setIncludeSubfolders,
                            onToggleHidden = controller::setIncludeHidden,
                            onToggleChangedOnly = controller::setChangedOnly,
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        val rulesPane: @Composable (Modifier) -> Unit = { mod ->
                            AnimatedContent(
                                targetState = state.editorMode,
                                transitionSpec = { fadeIn() togetherWith fadeOut() },
                                modifier = mod,
                            ) { mode ->
                                when (mode) {
                                    EditorMode.SIMPLE -> SimpleRulesPanel(
                                        config = state.simpleConfig,
                                        onUpdate = controller::updateSimpleConfig,
                                        onClear = controller::clearCurrentRules,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    EditorMode.ADVANCED -> AdvancedRulesPanel(
                                        rules = state.advancedRules,
                                        presets = state.presets,
                                        activePresetId = state.activePresetId,
                                        onAddRule = controller::addRule,
                                        onUpdateRule = controller::updateRule,
                                        onToggleEnabled = controller::toggleRuleEnabled,
                                        onToggleCollapsed = controller::toggleRuleCollapsed,
                                        onMoveRule = controller::moveRule,
                                        onRemoveRule = controller::removeRule,
                                        onClearRules = controller::clearCurrentRules,
                                        onLoadPreset = controller::loadPreset,
                                        onOpenSavePreset = { showSavePreset = true },
                                        onOpenRenamePreset = { presetToRename = it },
                                        onDeletePreset = controller::deletePreset,
                                        onOpenImportPresets = { showImportPresets = true },
                                        onExportPresets = {
                                            controller.copyText(controller.exportPresetsJson())
                                        },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }

                        val previewPane: @Composable (Modifier) -> Unit = { mod ->
                            PreviewPane(
                                items = state.visiblePreviewItems,
                                summary = state.summary,
                                hasSourceLoaded = state.rootRef != null,
                                showSubfolderPaths = state.includeSubfolders,
                                isScanning = state.isScanning,
                                scannedCount = state.scannedCount,
                                isExecuting = state.isExecuting,
                                executionDone = state.executionDone,
                                executionTotal = state.executionTotal,
                                canExecute = state.canExecute,
                                undoCount = state.undoStack.size,
                                onCancelScan = controller::cancelScan,
                                onExecute = controller::executeRename,
                                onUndo = controller::undoLastBatch,
                                modifier = mod,
                            )
                        }

                        if (isWide) {
                            Row(modifier = Modifier.fillMaxSize()) {
                                rulesPane(Modifier.width(420.dp).fillMaxHeight())
                                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                previewPane(Modifier.weight(1f).fillMaxHeight())
                            }
                        } else {
                            Box(modifier = Modifier.fillMaxSize()) {
                                if (compactTab == 0) {
                                    rulesPane(Modifier.fillMaxSize())
                                } else {
                                    previewPane(Modifier.fillMaxSize())
                                }
                            }
                        }
                    }
                }
            }

            if (showActivityLog) {
                ActivityLogDialog(
                    entries = state.activityLog,
                    onCopyLog = { controller.copyText(controller.formatActivityLogText()) },
                    onClearLog = controller::clearActivityLog,
                    onDismiss = { showActivityLog = false },
                )
            }

            if (showSettings) {
                SettingsDialog(
                    themeMode = state.themeMode,
                    language = state.language,
                    onSelectTheme = controller::setThemeMode,
                    onSelectLanguage = controller::setLanguage,
                    onDismiss = { showSettings = false },
                )
            }

            if (showSavePreset) {
                PresetNameDialog(
                    title = strings.presetSave,
                    onConfirm = { name ->
                        controller.savePreset(name)
                        showSavePreset = false
                    },
                    onDismiss = { showSavePreset = false },
                )
            }

            presetToRename?.let { target ->
                PresetNameDialog(
                    title = strings.presetRename,
                    initialName = target.name,
                    onConfirm = { name ->
                        controller.renamePreset(target.id, name)
                        presetToRename = null
                    },
                    onDismiss = { presetToRename = null },
                )
            }

            if (showImportPresets) {
                PresetJsonImportDialog(
                    errorText = state.presetError,
                    onImport = { raw ->
                        val result = controller.importPresetsJson(raw)
                        if (result.isSuccess) showImportPresets = false
                    },
                    onDismiss = { showImportPresets = false },
                )
            }
        }
    }
}

@Composable
private fun NameCraftTopBar(
    editorMode: EditorMode,
    onModeChange: (EditorMode) -> Unit,
    logCount: Int,
    onOpenLog: () -> Unit,
    onOpenSettings: () -> Unit,
    isCompact: Boolean,
) {
    val s = LocalAppStrings.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = s.appName,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )

                if (!isCompact) {
                    ModeSegmentedControl(
                        editorMode = editorMode,
                        onModeChange = onModeChange,
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onOpenLog) {
                        BadgedBox(
                            badge = {
                                if (logCount > 0) {
                                    Badge { Text(if (logCount > 99) "99+" else "$logCount") }
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.History, contentDescription = s.activityLog)
                        }
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Rounded.Settings, contentDescription = s.settings)
                    }
                }
            }
            if (isCompact) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ModeSegmentedControl(
                        editorMode = editorMode,
                        onModeChange = onModeChange,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }
    }
}

@Composable
private fun ModeSegmentedControl(
    editorMode: EditorMode,
    onModeChange: (EditorMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalAppStrings.current
    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        SegmentedButton(
            selected = editorMode == EditorMode.SIMPLE,
            onClick = { onModeChange(EditorMode.SIMPLE) },
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
        ) {
            Text(s.modeSimple)
        }
        SegmentedButton(
            selected = editorMode == EditorMode.ADVANCED,
            onClick = { onModeChange(EditorMode.ADVANCED) },
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
        ) {
            Text(s.modeAdvanced)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourceAndScopeBar(
    state: NameCraftUiState,
    onOpenFolder: () -> Unit,
    onAddFiles: () -> Unit,
    onResetDemo: () -> Unit,
    onFilterChange: (String) -> Unit,
    onTargetChange: (RenameTarget) -> Unit,
    onToggleSubfolders: (Boolean) -> Unit,
    onToggleHidden: (Boolean) -> Unit,
    onToggleChangedOnly: (Boolean) -> Unit,
) {
    val s = LocalAppStrings.current
    val restrictionNote = if (s.isChinese) {
        state.platformInfo.restrictionNoteZh ?: state.platformInfo.restrictionNote
    } else {
        state.platformInfo.restrictionNote
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.platformInfo.isDemoSandbox) {
                    FilledTonalButton(onClick = onResetDemo) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.resetSample)
                    }
                } else {
                    FilledTonalButton(onClick = onOpenFolder) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(s.openFolder)
                    }
                    if (state.platformInfo.supportsFilePicking) {
                        OutlinedButton(onClick = onAddFiles) {
                            Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(s.addFiles)
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = state.rootLabel ?: s.noFolderSelected,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (state.rootLabel != null) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (state.platformInfo.supportsDragAndDrop && state.rootRef == null) {
                    Text(
                        text = s.dropHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (restrictionNote != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        Icons.Rounded.Info,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.tertiary,
                    )
                    Text(
                        text = restrictionNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = state.filterQuery,
                    onValueChange = onFilterChange,
                    placeholder = { Text(s.filterPlaceholder) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    modifier = Modifier.width(260.dp),
                )

                FilterChip(
                    selected = state.target == RenameTarget.FILES_ONLY,
                    onClick = { onTargetChange(RenameTarget.FILES_ONLY) },
                    label = { Text(s.targetFiles) },
                )
                FilterChip(
                    selected = state.target == RenameTarget.FOLDERS_ONLY,
                    onClick = { onTargetChange(RenameTarget.FOLDERS_ONLY) },
                    label = { Text(s.targetFolders) },
                )
                FilterChip(
                    selected = state.target == RenameTarget.BOTH,
                    onClick = { onTargetChange(RenameTarget.BOTH) },
                    label = { Text(s.targetBoth) },
                )
                FilterChip(
                    selected = state.includeSubfolders,
                    onClick = { onToggleSubfolders(!state.includeSubfolders) },
                    label = { Text(s.includeSubfolders) },
                )
                FilterChip(
                    selected = state.includeHidden,
                    onClick = { onToggleHidden(!state.includeHidden) },
                    label = { Text(s.includeHidden) },
                )
                FilterChip(
                    selected = state.changedOnly,
                    onClick = { onToggleChangedOnly(!state.changedOnly) },
                    label = { Text(s.changedOnly) },
                )
            }
        }
    }
}

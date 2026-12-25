package com.namecraft

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.namecraft.i18n.EnglishStrings
import com.namecraft.i18n.LocalAppStrings
import com.namecraft.model.EditorMode
import com.namecraft.model.RulePreset
import com.namecraft.model.ThemeMode
import com.namecraft.platform.createPlatformFileSystem
import com.namecraft.platform.createPlatformStorage
import com.namecraft.state.NameCraftController
import com.namecraft.state.NameCraftUiState
import com.namecraft.ui.components.ActivityLogDialog
import com.namecraft.ui.components.AdvancedRulesPanel
import com.namecraft.ui.components.BrandMark
import com.namecraft.ui.components.PillSegmentedControl
import com.namecraft.ui.components.PresetDeleteDialog
import com.namecraft.ui.components.PresetJsonImportDialog
import com.namecraft.ui.components.PresetNameDialog
import com.namecraft.ui.components.PreviewPane
import com.namecraft.ui.components.SimpleRulesPanel
import com.namecraft.ui.components.WithTooltip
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
    isDropTargetActive: Boolean = false,
) {
    val state by controller.state.collectAsState()
    val strings = EnglishStrings
    val snackbarHostState = remember { SnackbarHostState() }

    var showActivityLog by remember { mutableStateOf(false) }
    var showSavePreset by remember { mutableStateOf(false) }
    var presetToDelete by remember { mutableStateOf<RulePreset?>(null) }
    var presetToRename by remember { mutableStateOf<RulePreset?>(null) }
    var showImportPresets by remember { mutableStateOf(false) }
    var compactTab by remember { mutableStateOf(0) }

    LaunchedEffect(state.statusBanner) {
        val msg = state.statusBanner
        if (msg != null) {
            val result = snackbarHostState.showSnackbar(
                message = msg,
                actionLabel = if (state.bannerOffersUndo) strings.undoButton else null,
                withDismissAction = true,
                duration = if (state.bannerOffersUndo) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            controller.dismissBanner()
            if (result == SnackbarResult.ActionPerformed) controller.undoLastBatch()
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
                    .background(MaterialTheme.colorScheme.background)
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                val isWide = maxWidth >= 840.dp

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    snackbarHost = { SnackbarHost(snackbarHostState, Modifier.padding(bottom = 60.dp)) },
                    topBar = {
                        NameCraftHeader(
                            state = state,
                            isCompact = !isWide,
                            onModeChange = controller::setEditorMode,
                            onOpenLog = { showActivityLog = true },
                            onCycleTheme = controller::cycleThemeMode,
                        )
                    },
                    bottomBar = {
                        if (!isWide) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                tonalElevation = 0.dp,
                            ) {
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
                    val rulesContent: @Composable () -> Unit = {
                        Column(modifier = Modifier.fillMaxSize()) {
                            SourceCardHeader(
                                state = state,
                                isCompact = !isWide,
                                onOpenFolder = controller::openFolder,
                                onAddFiles = controller::addFiles,
                                onResetDemo = controller::resetDemo,
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                            AnimatedContent(
                                targetState = state.editorMode,
                                transitionSpec = { fadeIn() togetherWith fadeOut() },
                                modifier = Modifier.weight(1f).fillMaxWidth(),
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
                                        onDeletePreset = { presetToDelete = it },
                                        onOpenImportPresets = { showImportPresets = true },
                                        onExportPresets = { controller.copyText(controller.exportPresetsJson()) },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }

                    val previewContent: @Composable () -> Unit = {
                        PreviewPane(
                            items = state.visiblePreviewItems,
                            summary = state.summary,
                            hasSourceLoaded = state.rootRef != null,
                            filterQuery = state.filterQuery,
                            target = state.target,
                            includeSubfolders = state.includeSubfolders,
                            includeHidden = state.includeHidden,
                            changedOnly = state.changedOnly,
                            isScanning = state.isScanning,
                            scannedCount = state.scannedCount,
                            isExecuting = state.isExecuting,
                            executionDone = state.executionDone,
                            executionTotal = state.executionTotal,
                            canExecute = state.canExecute,
                            undoCount = state.undoStack.size,
                            rulesApplied = state.rulesApplied,
                            issuesOnly = state.issuesOnly,
                            supportsDrop = state.platformInfo.supportsDragAndDrop,
                            supportsFilePicking = state.platformInfo.supportsFilePicking,
                            onOpenFolder = controller::openFolder,
                            onAddFiles = controller::addFiles,
                            onToggleIssuesOnly = controller::setIssuesOnly,
                            onReapplyRules = controller::reapplyRules,
                            onFilterChange = controller::setFilterQuery,
                            onTargetChange = controller::setTarget,
                            onToggleSubfolders = controller::setIncludeSubfolders,
                            onToggleHidden = controller::setIncludeHidden,
                            onToggleChangedOnly = controller::setChangedOnly,
                            onCancelScan = controller::cancelScan,
                            onExecute = controller::executeRename,
                            onUndo = controller::undoLastBatch,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    if (isWide) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp, top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                modifier = Modifier.width(360.dp).fillMaxHeight(),
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                            ) {
                                rulesContent()
                            }
                            Surface(
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                                shape = RoundedCornerShape(22.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                            ) {
                                previewContent()
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Surface(
                                modifier = Modifier.fillMaxSize(),
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            ) {
                                AnimatedContent(
                                    targetState = compactTab,
                                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                                ) { tab ->
                                    if (tab == 0) rulesContent() else previewContent()
                                }
                            }
                        }
                    }
                }
            }

            if (isDropTargetActive) DropOverlay()

            if (showActivityLog) {
                ActivityLogDialog(
                    entries = state.activityLog,
                    onCopyLog = { controller.copyText(controller.formatActivityLogText()) },
                    onClearLog = controller::clearActivityLog,
                    onDismiss = { showActivityLog = false },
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

            presetToDelete?.let { target ->
                PresetDeleteDialog(
                    presetName = target.name,
                    onConfirm = {
                        controller.deletePreset(target.id)
                        presetToDelete = null
                    },
                    onDismiss = { presetToDelete = null },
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
private fun DropOverlay() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.95f))
            .padding(20.dp)
            .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(22.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                Icons.Rounded.FolderOpen,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = LocalAppStrings.current.dropOverlay,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
    }
}

@Composable
private fun NameCraftHeader(
    state: NameCraftUiState,
    isCompact: Boolean,
    onModeChange: (EditorMode) -> Unit,
    onOpenLog: () -> Unit,
    onCycleTheme: () -> Unit,
) {
    val s = LocalAppStrings.current
    val themeIcon = when (state.themeMode) {
        ThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
        ThemeMode.LIGHT -> Icons.Rounded.LightMode
        ThemeMode.DARK -> Icons.Rounded.DarkMode
    }
    val themeLabel = when (state.themeMode) {
        ThemeMode.SYSTEM -> s.themeSystem
        ThemeMode.LIGHT -> s.themeLight
        ThemeMode.DARK -> s.themeDark
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                BrandMark(modifier = Modifier.size(28.dp))
                Text(
                    text = s.appName,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                if (state.platformInfo.isDemoSandbox) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.tertiaryContainer)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = s.sandboxBadge,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                }
            }

            if (!isCompact) {
                PillSegmentedControl(
                    options = listOf(EditorMode.SIMPLE, EditorMode.ADVANCED),
                    selected = state.editorMode,
                    onSelect = onModeChange,
                    labelOf = { if (it == EditorMode.SIMPLE) s.modeSimple else s.modeAdvanced },
                    modifier = Modifier.width(220.dp),
                    height = 34.dp,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                WithTooltip(s.activityLog) {
                    IconButton(onClick = onOpenLog, modifier = Modifier.size(36.dp)) {
                        BadgedBox(
                            badge = {
                                if (state.activityLog.isNotEmpty()) {
                                    Badge { Text(if (state.activityLog.size > 99) "99+" else "${state.activityLog.size}") }
                                }
                            }
                        ) {
                            Icon(
                                Icons.Rounded.History,
                                contentDescription = s.activityLog,
                                modifier = Modifier.size(20.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                WithTooltip("${s.themeName}: $themeLabel") {
                    IconButton(onClick = onCycleTheme, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = themeIcon,
                            contentDescription = s.themeToggleDesc(themeLabel),
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (isCompact) {
            PillSegmentedControl(
                options = listOf(EditorMode.SIMPLE, EditorMode.ADVANCED),
                selected = state.editorMode,
                onSelect = onModeChange,
                labelOf = { if (it == EditorMode.SIMPLE) s.modeSimple else s.modeAdvanced },
                modifier = Modifier.fillMaxWidth(),
                height = 34.dp,
            )
        }
    }
}

@Composable
private fun SourceCardHeader(
    state: NameCraftUiState,
    isCompact: Boolean,
    onOpenFolder: () -> Unit,
    onAddFiles: () -> Unit,
    onResetDemo: () -> Unit,
) {
    val s = LocalAppStrings.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    Icons.Rounded.FolderOpen,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = state.rootLabel ?: s.noFolderSelected,
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = if (state.rootLabel != null) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (state.platformInfo.isDemoSandbox) {
                FilledTonalButton(
                    onClick = onResetDemo,
                    enabled = !state.isExecuting,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.height(30.dp),
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(s.resetSample, style = MaterialTheme.typography.labelSmall)
                }
            } else {
                FilledTonalButton(
                    onClick = onOpenFolder,
                    enabled = !state.isExecuting,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.height(30.dp),
                ) {
                    Text(s.openFolder, style = MaterialTheme.typography.labelSmall)
                }
                if (state.platformInfo.supportsFilePicking) {
                    OutlinedButton(
                        onClick = onAddFiles,
                        enabled = !state.isExecuting,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(30.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(s.addFiles, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }

        val note = state.platformInfo.restrictionNote
        if (note != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    Icons.Rounded.Info,
                    contentDescription = null,
                    modifier = Modifier.size(13.dp),
                    tint = MaterialTheme.colorScheme.tertiary,
                )
                Text(
                    text = note,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, lineHeight = 14.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else if (state.platformInfo.supportsDragAndDrop && state.rootRef == null && isCompact) {
            Text(
                text = s.dropHint,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

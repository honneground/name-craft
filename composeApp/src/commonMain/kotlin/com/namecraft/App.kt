package com.namecraft

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Preview
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.namecraft.engine.UpdateStatus
import com.namecraft.i18n.BatchStrings
import com.namecraft.i18n.EnglishStrings
import com.namecraft.i18n.LocalAppStrings
import com.namecraft.i18n.SettingsStrings
import com.namecraft.model.EditorMode
import com.namecraft.platform.PlatformKind
import com.namecraft.platform.createPlatformFileSystem
import com.namecraft.platform.createPlatformStorage
import com.namecraft.state.BannerKind
import com.namecraft.state.NameCraftController
import com.namecraft.state.NameCraftUiState
import com.namecraft.state.SidePanel
import com.namecraft.state.batchKind
import com.namecraft.ui.components.ActivityPanel
import com.namecraft.ui.components.AdvancedRulesPanel
import com.namecraft.ui.components.AppButton
import com.namecraft.ui.components.AppearancePanel
import com.namecraft.ui.components.AppearanceTab
import com.namecraft.ui.components.BrandMark
import com.namecraft.ui.components.ConfirmDialog
import com.namecraft.ui.components.ExtraSteps
import com.namecraft.ui.components.IconAction
import com.namecraft.ui.components.LabeledSwitch
import com.namecraft.ui.components.MenuItem
import com.namecraft.ui.components.MoreMenu
import com.namecraft.ui.components.PreviewPane
import com.namecraft.ui.components.SettingsPanel
import com.namecraft.ui.components.SettingsTab
import com.namecraft.ui.components.SidePage
import com.namecraft.ui.components.SimpleRulesPanel
import com.namecraft.ui.components.SystemColors
import com.namecraft.ui.components.ToastHost
import com.namecraft.ui.components.ToastVisuals
import com.namecraft.ui.components.UpdateDialog
import com.namecraft.ui.components.sideWidth
import com.namecraft.ui.theme.LocalUi
import com.namecraft.ui.theme.Motion
import com.namecraft.ui.theme.NameCraftTheme

private val RulesWidth = 348.dp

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
    initialAppearanceTab: AppearanceTab = AppearanceTab.THEME,
    initialSettingsTab: SettingsTab = SettingsTab.RENAMING,
) {
    val state by controller.state.collectAsState()
    val updates by controller.updates.state.collectAsState()
    val strings = EnglishStrings
    val snackbar = remember { SnackbarHostState() }
    // Everything begins with the files, so the page that asks for them comes first.
    var compactTab by remember { mutableStateOf(1) }
    // A transfer may go on, or wait for an answer, right after the start. Both show in the preview.
    val hasTransfer = state.unfinished != null || (state.isExecuting && state.canPause)
    LaunchedEffect(hasTransfer) { if (hasTransfer) compactTab = 1 }
    // Whoever opens a folder wants to see what is in it.
    LaunchedEffect(state.rootRef) { if (state.rootRef != null) compactTab = 1 }

    val systemColors = remember(dynamicLightColorScheme, dynamicDarkColorScheme) {
        if (dynamicLightColorScheme == null || dynamicDarkColorScheme == null) null
        else SystemColors(dynamicLightColorScheme, dynamicDarkColorScheme)
    }

    LaunchedEffect(state.statusBanner) {
        val message = state.statusBanner ?: return@LaunchedEffect
        val result = snackbar.showSnackbar(
            ToastVisuals(message, strings.undoButton.takeIf { state.bannerOffersUndo }, state.bannerKind),
        )
        controller.dismissBanner()
        if (result == SnackbarResult.ActionPerformed) controller.undoLastBatch()
    }

    // Here and not in the controller, which on Android also works without a window.
    LaunchedEffect(Unit) {
        controller.updates.resume()
        if (state.settings.checkForUpdates) controller.updates.checkAtStart()
    }
    LaunchedEffect(updates.isAnnounced) {
        val update = updates.status as? UpdateStatus.Available
        if (!updates.isAnnounced || update == null) return@LaunchedEffect
        val result = snackbar.showSnackbar(
            ToastVisuals(SettingsStrings.updateAvailable(update.version), SettingsStrings.UPDATES_SHOW, BannerKind.INFO),
        )
        if (result == SnackbarResult.ActionPerformed) controller.updates.show() else controller.updates.dismissAnnouncement()
    }

    CompositionLocalProvider(LocalAppStrings provides strings) {
        NameCraftTheme(state.settings, dynamicLightColorScheme, dynamicDarkColorScheme) {
            val colors = MaterialTheme.colorScheme
            val panel: @Composable (SidePanel) -> Unit = { panel ->
                when (panel) {
                    SidePanel.APPEARANCE -> AppearancePanel(
                        settings = state.settings,
                        platform = state.platformInfo,
                        systemColors = systemColors,
                        onChange = controller::updateSettings,
                        onReset = controller::resetAppearance,
                        onClose = controller::closeSide,
                        initialTab = initialAppearanceTab,
                    )
                    SidePanel.SETTINGS -> SettingsPanel(
                        settings = state.settings,
                        platform = state.platformInfo,
                        onChange = controller::updateSettings,
                        onReset = controller::resetSettings,
                        onClose = controller::closeSide,
                        updateStatus = updates.status,
                        onCheckForUpdates = controller.updates::check,
                        onShowUpdate = controller.updates::show,
                        onOpenSamples = if (!state.platformInfo.isDemoSandbox) null else {
                            {
                                controller.openSamples()
                                controller.closeSide()
                            }
                        },
                        initialTab = initialSettingsTab,
                    )
                    SidePanel.ACTIVITY -> ActivityPanel(
                        entries = state.activityLog,
                        onCopy = { controller.copyText(controller.formatActivityLogText()) },
                        onClear = controller::clearActivityLog,
                        onClose = controller::closeSide,
                    )
                }
            }
            BoxWithConstraints(
                Modifier.fillMaxSize().background(colors.surfaceContainer).windowInsetsPadding(WindowInsets.safeDrawing)
                    // Old versions of Android pass a lost focus on to the first thing that takes it. That
                    // must not be a text field, which would bring up the keyboard.
                    .focusTarget(),
            ) {
                val isWide = maxWidth >= 760.dp
                Column(Modifier.fillMaxSize()) {
                    TopBar(state, controller, isWide)
                    if (isWide) {
                        Row(Modifier.weight(1f)) {
                            RulesPane(state, controller, Modifier.width(RulesWidth).fillMaxHeight())
                            PreviewPane(state, controller, Modifier.weight(1f).fillMaxHeight().padding(end = LocalUi.current.edge), panel)
                        }
                    } else {
                        AnimatedContent(compactTab, Modifier.weight(1f).clipToBounds(), { Motion.sideways(targetState > initialState) }) { tab ->
                            if (tab == 0) RulesPane(state, controller, Modifier.fillMaxSize())
                            else PreviewPane(state, controller, Modifier.fillMaxSize().padding(horizontal = LocalUi.current.edge))
                        }
                        CompactTabs(state, compactTab) { compactTab = it }
                    }
                }
                if (!isWide) SidePage(state.sidePanel, panel)
                // Over the list, and clear of what is open beside it and of the buttons below, which often come next.
                val isOpen = state.sidePanel != null || state.viewedId != null
                val side = sideWidth(maxWidth - RulesWidth - LocalUi.current.edge).takeIf { isWide && isOpen }
                val right by animateDpAsState(side ?: 0.dp, Motion.calm())
                ToastHost(
                    state = snackbar,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(start = if (isWide) RulesWidth else 0.dp, end = right, bottom = if (isWide) 64.dp else 182.dp),
                )
            }

            AnimatedVisibility(
                visible = isDropTargetActive,
                enter = fadeIn(tween(140)) + scaleIn(Motion.lively(), initialScale = 0.94f),
                exit = fadeOut(tween(140)),
            ) { DropOverlay() }

            (updates.status as? UpdateStatus.Available)?.takeIf { updates.isShown }?.let {
                UpdateDialog(it, updates.install, controller.updates, isIdle = !state.isExecuting, onCopy = controller::copyText)
            }

            if (state.isConfirmingRename) {
                ConfirmDialog(
                    title = BatchStrings.confirmTitle(state.batchKind, state.summary.changedCount),
                    body = BatchStrings.confirmBody(state.batchKind, state.rootLabel ?: "", state.activeTransfer?.label),
                    confirmLabel = BatchStrings.button(state.batchKind, 0),
                    onConfirm = controller::executeRename,
                    onDismiss = controller::dismissRenameConfirmation,
                )
            }
        }
    }
}

@Composable
private fun TopBar(state: NameCraftUiState, controller: NameCraftController, isWide: Boolean) {
    val s = LocalAppStrings.current
    val ui = LocalUi.current
    val colors = MaterialTheme.colorScheme
    val canLoad = !state.isExecuting
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = ui.inset, end = ui.edge, top = ui.gap, bottom = ui.gap),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(ui.gap),
    ) {
        // On a computer the window has the icon and the name of the app in its own title bar.
        val hasTitleBar = state.platformInfo.kind == PlatformKind.DESKTOP
        if (!hasTitleBar) {
            BrandMark(Modifier.size(28.dp))
            if (isWide) Text(s.appName, Modifier.padding(end = 8.dp), style = MaterialTheme.typography.titleMedium)
        }
        if (hasTitleBar || (isWide && state.rootLabel != null)) {
            Icon(Icons.Rounded.Folder, null, Modifier.size(if (hasTitleBar) 22.dp else 18.dp), tint = colors.onSurfaceVariant)
        }
        Text(
            // A phone has no room for the path, and the folder itself comes last in it.
            text = state.rootLabel?.let { if (isWide) it else it.trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\') } ?: if (isWide || hasTitleBar) s.noFolderSelected else s.appName,
            modifier = Modifier.weight(1f),
            style = if (isWide && !hasTitleBar) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleMedium,
            color = if (state.rootLabel == null || (isWide && !hasTitleBar)) colors.onSurfaceVariant else colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        AnimatedVisibility(
            visible = state.undoStack.isNotEmpty(),
            enter = expandHorizontally(Motion.calm(), Alignment.End, clip = false) + Motion.popIn,
            exit = shrinkHorizontally(Motion.calm(), Alignment.End, clip = false) + Motion.popOut,
        ) {
            // Counts down to nothing while it goes away.
            val label = s.undoWithCount(state.undoStack.size.coerceAtLeast(1))
            val icon = Icons.AutoMirrored.Rounded.Undo
            if (isWide) AppButton(label, controller::undoLastBatch, icon = icon, enabled = state.isIdle)
            else IconAction(icon, s.undoButton, controller::undoLastBatch, enabled = state.isIdle)
        }
        when {
            !state.platformInfo.canOpenFolders -> {}
            isWide -> {
                AppButton(s.openFolder, controller::openFolder, icon = Icons.Rounded.FolderOpen, enabled = canLoad)
                if (state.platformInfo.supportsFilePicking) AppButton(s.addFiles, controller::addFiles, enabled = canLoad)
            }
            else -> {
                IconAction(Icons.Rounded.FolderOpen, s.openFolder, controller::openFolder, enabled = canLoad)
                if (state.platformInfo.supportsFilePicking) {
                    IconAction(Icons.AutoMirrored.Rounded.NoteAdd, s.addFiles, controller::addFiles, enabled = canLoad)
                }
            }
        }
        val panels = listOf(
            Triple(SidePanel.ACTIVITY, s.activityLog, Icons.Rounded.History),
            Triple(SidePanel.APPEARANCE, SettingsStrings.APPEARANCE, Icons.Rounded.Palette),
            Triple(SidePanel.SETTINGS, s.settings, Icons.Rounded.Settings),
        )
        if (isWide) {
            for ((panel, label, icon) in panels) {
                IconAction(icon, label, { controller.togglePanel(panel) }, active = state.sidePanel == panel)
            }
        } else {
            MoreMenu(s.more) { close ->
                for ((panel, label, icon) in panels) {
                    MenuItem(label, icon) {
                        close()
                        controller.openPanel(panel)
                    }
                }
            }
        }
    }
}

@Composable
private fun RulesPane(state: NameCraftUiState, controller: NameCraftController, modifier: Modifier) {
    val s = LocalAppStrings.current
    val ui = LocalUi.current
    Column(modifier) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = ui.inset + ui.edge, end = ui.edge),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(s.tabRules, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            // Its switch stands right above those in the cards below.
            LabeledSwitch(s.modeAdvanced, state.editorMode == EditorMode.ADVANCED, {
                controller.setEditorMode(if (it) EditorMode.ADVANCED else EditorMode.SIMPLE)
            })
        }
        val content = Modifier.weight(1f).fillMaxWidth()
        AnimatedContent(state.editorMode, content.clipToBounds(), { Motion.sideways(targetState > initialState) }) { mode ->
            when (mode) {
                EditorMode.SIMPLE -> SimpleRulesPanel(
                    config = state.simpleConfig,
                    onUpdate = controller::updateSimpleConfig,
                    onClear = controller::clearCurrentRules,
                    modifier = Modifier.fillMaxSize(),
                ) { ExtraSteps(state, controller) }
                EditorMode.ADVANCED -> AdvancedRulesPanel(state, controller, Modifier.fillMaxSize())
            }
        }
        state.sourceNote?.let { note ->
            Text(
                text = note,
                modifier = Modifier.padding(start = ui.inset + ui.edge, end = ui.edge, bottom = ui.edge),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CompactTabs(state: NameCraftUiState, selected: Int, onSelect: (Int) -> Unit) {
    val s = LocalAppStrings.current
    val colors = MaterialTheme.colorScheme
    NavigationBar(
        modifier = Modifier.height(64.dp),
        containerColor = colors.surfaceContainer,
        tonalElevation = 0.dp,
        windowInsets = WindowInsets(0, 0, 0, 0),
    ) {
        NavigationBarItem(
            selected = selected == 0,
            onClick = { onSelect(0) },
            icon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
            label = { Text(s.tabRules) },
        )
        NavigationBarItem(
            selected = selected == 1,
            onClick = { onSelect(1) },
            icon = {
                val issues = state.summary.blockingCount
                val changes = state.summary.changedCount
                BadgedBox(
                    badge = {
                        if (issues > 0) Badge { Text("$issues") }
                        else if (changes > 0) Badge(containerColor = colors.primary, contentColor = colors.onPrimary) { Text("$changes") }
                    },
                ) { Icon(Icons.Rounded.Preview, contentDescription = null) }
            },
            label = { Text(s.tabPreview) },
        )
    }
}

@Composable
private fun DropOverlay() {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surfaceContainer.copy(alpha = 0.9f))
            .padding(16.dp)
            .background(colors.primaryContainer, LocalUi.current.shapes.panel),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Rounded.FolderOpen, null, Modifier.size(48.dp), tint = colors.onPrimaryContainer)
            Text(LocalAppStrings.current.dropOverlay, style = MaterialTheme.typography.headlineSmall, color = colors.onPrimaryContainer)
        }
    }
}

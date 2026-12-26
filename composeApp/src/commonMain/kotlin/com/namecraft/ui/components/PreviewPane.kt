package com.namecraft.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.triStateToggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.namecraft.engine.DateFormatter
import com.namecraft.engine.SizeFormatter
import com.namecraft.i18n.BatchStrings
import com.namecraft.i18n.LocalAppStrings
import com.namecraft.i18n.ViewerStrings
import com.namecraft.model.AppSettings
import com.namecraft.model.ChangeHighlight
import com.namecraft.model.DiffSegment
import com.namecraft.model.DiffType
import com.namecraft.model.FileItem
import com.namecraft.model.IssueSeverity
import com.namecraft.model.PreviewItem
import com.namecraft.model.RenameTarget
import com.namecraft.model.SortKey
import com.namecraft.model.StateChange
import com.namecraft.platform.PlatformKind
import com.namecraft.state.NameCraftController
import com.namecraft.state.NameCraftUiState
import com.namecraft.state.UnfinishedTransfer
import com.namecraft.state.batchKind
import com.namecraft.ui.theme.DiffColors
import com.namecraft.ui.theme.LocalDiffColors
import com.namecraft.ui.theme.LocalUi
import com.namecraft.ui.theme.Motion
import com.namecraft.ui.theme.kindColors
import com.namecraft.ui.theme.rememberLast
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private val SizeColumn = 76.dp
private val DateColumn = 122.dp
private val ColumnGap = 16.dp
private val IconGap = 11.dp
private val HandleWidth = 20.dp
private val MenuWidth = 28.dp

private val DoubleClick = 350.milliseconds

/** Rows are set apart by the window showing through, not by lines. */
internal val RowGap = 2.dp

@Composable
fun PreviewPane(state: NameCraftUiState, controller: NameCraftController, modifier: Modifier = Modifier) {
    val ui = LocalUi.current
    val hasSource = state.rootRef != null
    var editing by remember { mutableStateOf<PreviewItem?>(null) }
    var pastingNames by remember { mutableStateOf(false) }
    BoxWithConstraints(modifier) {
        val isWide = maxWidth >= 540.dp
        val singleRow = maxWidth >= 800.dp
        Column(Modifier.fillMaxSize()) {
            if (hasSource) Toolbar(state, controller, isWide, singleRow) { pastingNames = true }
            WithViewer(
                state, controller, Modifier.weight(1f), onEdit = { editing = it },
                below = {
                    BoxWithConstraints {
                        val hasRoom = maxWidth >= 460.dp
                        Column {
                            Progress(state, controller)
                            Unfinished(state, controller)
                            if (hasSource) ActionBar(state, controller, hasRoom)
                        }
                    }
                },
            ) {
                BoxWithConstraints(Modifier.fillMaxSize().padding(bottom = if (hasSource) 0.dp else ui.edge)) {
                    // The viewer takes its room from here, so the columns go by what is left.
                    val isListWide = maxWidth >= 460.dp
                    val columns = VisibleColumns(
                        size = state.settings.showSize && maxWidth >= 640.dp,
                        modified = state.settings.showModified && maxWidth >= 740.dp,
                        isRoomy = maxWidth >= 640.dp,
                    )
                    val shown = when {
                        !hasSource -> Shown.START
                        state.visiblePreviewItems.isEmpty() -> Shown.NOTHING
                        else -> Shown.LIST
                    }
                    AnimatedContent(shown, Modifier.fillMaxSize().clip(ui.shapes.panel), { Motion.swap() }) { part ->
                        when (part) {
                            Shown.START -> Blank { if (!state.isScanning) StartScreen(state, controller) }
                            Shown.NOTHING -> Blank { if (!state.isScanning && !state.isPreviewStale) NothingToShow(state) }
                            Shown.LIST -> Column(verticalArrangement = Arrangement.spacedBy(RowGap)) {
                                if (isListWide) ColumnHeader(state, controller, columns)
                                PreviewList(state, controller, columns, isListWide) { editing = it }
                            }
                        }
                    }
                }
            }
        }
    }
    editing?.let { entry ->
        NameEditDialog(
            entry = entry,
            onConfirm = {
                editing = null
                controller.setManualName(entry.item.id, it)
            },
            onDismiss = { editing = null },
        )
    }
    if (pastingNames) {
        NameListDialog(
            match = controller::matchNameList,
            itemCount = state.summary.totalMatched - state.summary.excludedCount,
            onApply = {
                pastingNames = false
                controller.applyNameList(it)
            },
            onDismiss = { pastingNames = false },
        )
    }
}

/** How much the viewer takes of a pane this wide; null where it covers the list instead. */
fun viewerWidth(pane: Dp): Dp? = if (pane >= 500.dp) (pane * 0.4f).coerceIn(240.dp, 400.dp) else null

/**
 * The [list], and what is in the item the user clicked. That pushes in from the right and narrows
 * the list and the buttons [below] it, so everything can be used together. A phone has no room for
 * two, so there it covers the list, but not the buttons.
 */
@Composable
private fun WithViewer(
    state: NameCraftUiState,
    controller: NameCraftController,
    modifier: Modifier,
    onEdit: (PreviewItem) -> Unit,
    below: @Composable () -> Unit,
    list: @Composable () -> Unit,
) = BoxWithConstraints(modifier.fillMaxWidth()) {
    val found = remember(state.viewedId, state.allItems) { state.viewedId?.let { id -> state.allItems.find { it.id == id } } }
    // What was open last stays drawn while it slides out, and while a batch gives it a new name.
    var last by remember { mutableStateOf(found) }
    SideEffect { if (found != null) last = found }
    val isOpen = found != null || (last != null && state.viewedId != null && (state.isExecuting || state.isScanning))
    val beside = viewerWidth(maxWidth)
    val isBeside = beside != null
    val width = beside ?: maxWidth

    val viewer: @Composable () -> Unit = {
        (found ?: last)?.let { item ->
            val entry = remember(item.id, state.previewItems) { state.previewItems.find { it.item.id == item.id } }
            FileViewer(
                item = item,
                newName = entry?.takeIf { it.isChanged }?.newName,
                settings = state.settings,
                look = { controller.fileSystem.look(it) },
                onStep = controller::viewNext,
                onEdit = { entry?.let(onEdit) },
                onClose = { controller.view(null) },
                modifier = Modifier.width(width).fillMaxHeight(),
            )
        }
    }
    val push = spring<IntSize>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                list()
                // Inside a column and a row, each of which has an animation of its own.
                androidx.compose.animation.AnimatedVisibility(
                    visible = isOpen && !isBeside,
                    enter = slideInHorizontally(spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)) { it },
                    exit = slideOutHorizontally(tween(180)) { it },
                ) { viewer() }
            }
            below()
        }
        AnimatedVisibility(
            visible = isOpen && isBeside,
            enter = expandHorizontally(push, expandFrom = Alignment.Start) + fadeIn(),
            exit = shrinkHorizontally(push, shrinkTowards = Alignment.Start) + fadeOut(),
        ) {
            Box(Modifier.padding(start = LocalUi.current.gap, bottom = LocalUi.current.edge)) { viewer() }
        }
    }
}

@Composable
private fun Blank(content: @Composable () -> Unit) = CompositionLocalProvider(LocalInContainer provides true) {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceBright)) { content() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Toolbar(
    state: NameCraftUiState,
    controller: NameCraftController,
    isWide: Boolean,
    singleRow: Boolean,
    onPasteNames: () -> Unit,
) {
    val s = LocalAppStrings.current
    val ui = LocalUi.current
    val filter: @Composable (Modifier) -> Unit = {
        AppTextField(
            value = state.filterQuery,
            onValueChange = controller::setFilterQuery,
            placeholder = s.filterPlaceholder,
            leadingIcon = Icons.Rounded.Search,
            clearable = true,
            pill = true,
            modifier = it,
        )
    }
    val target: @Composable (Modifier) -> Unit = {
        Segmented(
            options = listOf(RenameTarget.FILES_ONLY, RenameTarget.FOLDERS_ONLY, RenameTarget.BOTH),
            selected = state.target,
            onSelect = controller::setTarget,
            labelOf = { option ->
                when (option) {
                    RenameTarget.FILES_ONLY -> s.targetFiles
                    RenameTarget.FOLDERS_ONLY -> s.targetFolders
                    RenameTarget.BOTH -> s.targetBoth
                }
            },
            modifier = it,
            fill = !isWide,
        )
    }
    val options: @Composable () -> Unit = {
        CheckOption(s.includeSubfolders, state.includeSubfolders, controller::setIncludeSubfolders)
        CheckOption(s.includeHidden, state.includeHidden, controller::setIncludeHidden)
        CheckOption(s.changedOnly, state.changedOnly, controller::setChangedOnly)
    }
    val menu: @Composable () -> Unit = {
        MoreMenu(BatchStrings.LIST_MENU) { close ->
            @Composable
            fun item(label: String, icon: ImageVector, action: () -> Unit) = MenuItem(label, icon) {
                close()
                action()
            }
            item(BatchStrings.NAME_LIST, Icons.Rounded.ContentPaste, onPasteNames)
            item(BatchStrings.COPY_NAMES, Icons.Rounded.ContentCopy, controller::copyCurrentNames)
            // Wide lists have a box for this above their rows.
            if (!isWide && state.summary.excludedCount > 0) {
                item(BatchStrings.INCLUDE_ALL, Icons.Rounded.CheckBox) { controller.setAllIncluded(true) }
            }
            if (!isWide && state.summary.excludedCount < state.summary.totalMatched) {
                item(BatchStrings.INCLUDE_NONE, Icons.Rounded.CheckBoxOutlineBlank) { controller.setAllIncluded(false) }
            }
            if (state.manualOrder == null) {
                item(BatchStrings.ARRANGE, Icons.Rounded.DragIndicator) { controller.setManualOrder(true) }
            } else {
                item(BatchStrings.SORT_AGAIN, Icons.Rounded.SwapVert) { controller.setManualOrder(false) }
            }
            if (state.manualNames.isNotEmpty()) {
                item(BatchStrings.dropManual(state.manualNames.size), Icons.Rounded.RestartAlt, controller::clearManualNames)
            }
        }
    }
    if (singleRow) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = ui.gap),
            horizontalArrangement = Arrangement.spacedBy(ui.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            filter(Modifier.weight(1f))
            if (state.canRenameFolders) target(Modifier)
            options()
            menu()
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth().padding(bottom = ui.gap),
            verticalArrangement = Arrangement.spacedBy(ui.gap),
        ) {
            if (isWide) {
                Row(horizontalArrangement = Arrangement.spacedBy(ui.gap)) {
                    filter(Modifier.weight(1f))
                    if (state.canRenameFolders) target(Modifier)
                    menu()
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(ui.gap)) {
                    filter(Modifier.weight(1f))
                    menu()
                }
                if (state.canRenameFolders) target(Modifier.fillMaxWidth())
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) { options() }
        }
    }
}

private enum class Shown { START, NOTHING, LIST }

internal data class VisibleColumns(val size: Boolean, val modified: Boolean, val isRoomy: Boolean = true)

@Composable
private fun ColumnHeader(state: NameCraftUiState, controller: NameCraftController, columns: VisibleColumns) {
    val settings = state.settings
    val s = LocalAppStrings.current
    val ui = LocalUi.current

    @Composable
    fun title(text: String, key: SortKey?, modifier: Modifier, end: Boolean = false) {
        val active = key != null && settings.sortKey == key && state.manualOrder == null
        Row(
            modifier = modifier
                .then(if (key != null) Modifier.clickable(role = Role.Button) { controller.sortBy(key) } else Modifier)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp, if (end) Alignment.End else Alignment.Start),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            if (active) {
                val turn by animateFloatAsState(if (settings.sortDescending) 180f else 0f, Motion.lively())
                Icon(
                    imageVector = Icons.Rounded.ArrowUpward,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp).rotate(turn),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ui.shapes.inner)
            .background(MaterialTheme.colorScheme.surfaceBright)
            .padding(horizontal = ui.inset),
        horizontalArrangement = Arrangement.spacedBy(ColumnGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(IconGap), verticalAlignment = Alignment.CenterVertically) {
            if (state.manualOrder != null) Spacer(Modifier.width(HandleWidth))
            IncludeMark(
                state = when (state.summary.excludedCount) {
                    0 -> ToggleableState.On
                    state.summary.totalMatched -> ToggleableState.Off
                    else -> ToggleableState.Indeterminate
                },
                label = BatchStrings.INCLUDE_ALL,
            ) { controller.setAllIncluded(state.summary.excludedCount > 0) }
            title(s.currentNameHeader, SortKey.NAME, Modifier.weight(1f).padding(start = if (settings.showIcons) ui.tile + IconGap else 0.dp))
        }
        title(s.newNameHeader, null, Modifier.weight(1f))
        if (columns.size) title(s.sizeHeader, SortKey.SIZE, Modifier.width(SizeColumn), end = true)
        if (columns.modified) title(s.modifiedHeader, SortKey.MODIFIED, Modifier.width(DateColumn))
        Spacer(Modifier.width(MenuWidth))
    }
}

/** The box that takes an item into the batch. */
@Composable
private fun IncludeMark(state: ToggleableState, label: String, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(6.dp)
    val isOff = state == ToggleableState.Off
    val fill by animateColorAsState(if (isOff) colors.surfaceContainerHigh else colors.primary)
    val edge by animateColorAsState(if (isOff) colors.outline else colors.primary)
    Box(
        modifier = Modifier
            .size(width = 22.dp, height = 28.dp)
            .triStateToggleable(state, remember { MutableInteractionSource() }, indication = null, role = Role.Checkbox, onClick = onToggle)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(shape)
                .background(fill)
                .border(1.5.dp, edge, shape),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedVisibility(!isOff, enter = Motion.popIn, exit = Motion.popOut) {
                val icon = if (state == ToggleableState.Indeterminate) Icons.Rounded.Remove else Icons.Rounded.Check
                Icon(icon, null, Modifier.size(14.dp), tint = colors.onPrimary)
            }
        }
    }
}

/** What can be done with a row. The example on the appearance sheet has none of it. */
internal class RowActions(
    val view: () -> Unit,
    /** Whether the viewer shows this item. */
    val isViewed: Boolean,
    val setIncluded: (Boolean) -> Unit,
    val edit: () -> Unit,
    val useRules: () -> Unit,
    val toTop: () -> Unit,
    val toBottom: () -> Unit,
    /** Set while the list is arranged by hand. */
    val dragHandle: Modifier?,
    /** Without a mouse there is no hovering that could bring the menu up. */
    val alwaysShowMenu: Boolean,
)

@Composable
private fun RowMenu(entry: PreviewItem, actions: RowActions, visible: Boolean) {
    var open by remember { mutableStateOf(false) }
    val alpha by animateFloatAsState(if (visible || open) 1f else 0f, tween(120))
    Box(Modifier.width(MenuWidth).alpha(alpha)) {
        IconAction(Icons.Rounded.MoreVert, BatchStrings.ROW_MENU, { open = true }, size = MenuWidth, active = open)
        AppMenu(open, { open = false }) {
            @Composable
            fun item(label: String, icon: ImageVector, action: () -> Unit) = MenuItem(label, icon) {
                open = false
                action()
            }
            item(ViewerStrings.VIEW, Icons.Rounded.Visibility, actions.view)
            item(BatchStrings.EDIT_NAME, Icons.Rounded.Edit, actions.edit)
            if (entry.isManual) item(BatchStrings.USE_RULES, Icons.Rounded.RestartAlt, actions.useRules)
            item(BatchStrings.TO_TOP, Icons.Rounded.VerticalAlignTop, actions.toTop)
            item(BatchStrings.TO_BOTTOM, Icons.Rounded.VerticalAlignBottom, actions.toBottom)
        }
    }
}

@Composable
private fun PreviewList(
    state: NameCraftUiState,
    controller: NameCraftController,
    columns: VisibleColumns,
    isWide: Boolean,
    onEdit: (PreviewItem) -> Unit,
) {
    val settings = state.settings
    val listState = rememberLazyListState()
    val items = state.visiblePreviewItems
    val drag = rememberRowDrag(listState, controller::moveItem)
    val alwaysShowMenu = !isWide || state.platformInfo.kind == PlatformKind.ANDROID
    LaunchedEffect(state.viewedId) {
        val index = items.indexOfFirst { it.item.id == state.viewedId }
        val shown = listState.layoutInfo
        // Only the buttons of the viewer get to rows that are out of sight.
        if (index >= 0 && shown.visibleItemsInfo.none { it.index == index && it.offset >= 0 && it.offset + it.size <= shown.viewportEndOffset }) {
            listState.animateScrollToItem(index, -shown.viewportEndOffset / 3)
        }
    }
    // The first click shows the item without waiting for a second one, which then edits the name.
    var lastClick by remember { mutableStateOf<Pair<String, TimeMark>?>(null) }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(if (settings.showGridLines) RowGap else 0.dp),
        ) {
            itemsIndexed(items, key = { _, entry -> entry.item.id }) { index, entry ->
                val id = entry.item.id
                PreviewRow(
                    entry, settings, columns, isWide, index % 2 == 1, state.includeSubfolders,
                    // Slides to its new place when the order changes. The one under the finger is already there.
                    modifier = Modifier.animateItem(fadeInSpec = null, placementSpec = if (drag.id == id) null else Motion.calm(), fadeOutSpec = null),
                    isLast = index == items.lastIndex,
                    isDragged = drag.id == id,
                    actions = RowActions(
                        view = {
                            val before = lastClick
                            if (before != null && before.first == id && before.second.elapsedNow() < DoubleClick) {
                                lastClick = null
                                controller.view(id)
                                onEdit(entry)
                            } else {
                                lastClick = id to TimeSource.Monotonic.markNow()
                                controller.view(id.takeIf { it != state.viewedId })
                            }
                        },
                        isViewed = state.viewedId == id,
                        setIncluded = { controller.setIncluded(id, it) },
                        edit = { onEdit(entry) },
                        useRules = { controller.setManualName(id, null) },
                        toTop = { controller.moveItem(id, items.first().item.id) },
                        toBottom = { controller.moveItem(id, items.last().item.id) },
                        dragHandle = if (state.manualOrder == null) null else Modifier.pointerInput(id) { drag.follow(this, id) },
                        alwaysShowMenu = alwaysShowMenu,
                    ),
                )
            }
        }
        ListScrollbar(listState, Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(2.dp))
    }
}

@Composable
internal fun PreviewRow(
    entry: PreviewItem,
    settings: AppSettings,
    columns: VisibleColumns,
    isWide: Boolean,
    isOdd: Boolean,
    showPath: Boolean,
    modifier: Modifier = Modifier,
    /** Closes the container with its round corners, also when the list is shorter than the pane. */
    isLast: Boolean = false,
    isDragged: Boolean = false,
    actions: RowActions? = null,
) {
    val ui = LocalUi.current
    val noteIndent = (if (settings.showIcons) ui.tile + IconGap else 0.dp) + (if (actions != null) 22.dp + IconGap else 0.dp) +
        (if (actions?.dragHandle != null) HandleWidth + IconGap else 0.dp)
    val joint = if (settings.showGridLines) ui.shapes.inner else RoundedCornerShape(0.dp)
    val shape = if (isLast) joint.copy(bottomStart = ui.shapes.panel.bottomStart, bottomEnd = ui.shapes.panel.bottomEnd) else joint
    val colors = MaterialTheme.colorScheme
    // Where there is little room, long names wrap, so that their end stays readable.
    val lines = if (isWide && columns.isRoomy) 1 else 4
    val interactions = remember { MutableInteractionSource() }
    val hovered by interactions.collectIsHoveredAsState()
    val view by rememberUpdatedState(actions?.view ?: {})
    val strength by animateFloatAsState(if (entry.isExcluded) 0.45f else 1f)
    val faded = if (strength < 1f) Modifier.alpha(strength) else Modifier
    val wanted = when {
        isDragged -> colors.primaryContainer
        actions?.isViewed == true -> colors.secondaryContainer
        entry.hasBlockingIssue -> colors.errorContainer.copy(alpha = 0.55f).compositeOver(colors.surfaceBright)
        settings.stripedRows && isOdd -> colors.surfaceContainerLow
        hovered -> lerp(colors.surfaceBright, colors.primaryContainer, 0.45f)
        else -> colors.surfaceBright
    }
    val background by animateColorAsState(wanted, tween(120))
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .hoverable(interactions)
            .then(
                if (actions == null) Modifier
                else Modifier.pointerInput(entry.item.id) { detectTapGestures(onTap = { view() }) }.semantics {
                    onClick(ViewerStrings.VIEW) {
                        view()
                        true
                    }
                },
            )
            .padding(horizontal = ui.inset, vertical = ui.rowPadding),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(ColumnGap),
            verticalAlignment = if (isWide) Alignment.CenterVertically else Alignment.Top,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(IconGap),
                verticalAlignment = if (isWide || !entry.isChanged) Alignment.CenterVertically else Alignment.Top,
            ) {
                if (actions?.dragHandle != null) {
                    Box(actions.dragHandle.size(width = HandleWidth, height = 28.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.DragIndicator, BatchStrings.DRAG, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                    }
                }
                if (actions != null) {
                    IncludeMark(if (entry.isExcluded) ToggleableState.Off else ToggleableState.On, "${BatchStrings.INCLUDE} ${entry.item.name}") {
                        actions.setIncluded(entry.isExcluded)
                    }
                }
                if (settings.showIcons) Box(faded) { ItemIcon(entry.item) }
                Column(faded) {
                    if (showPath && entry.item.relativeParentPath.isNotEmpty()) {
                        Text(
                            text = entry.item.relativeParentPath + "/",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Name(entry.oldDiff, settings, entry.isChanged && !isWide, lines)
                    if (!isWide && entry.isChanged) NewName(entry, settings, lines)
                }
            }
            if (isWide) {
                Box(Modifier.weight(1f)) { if (entry.isChanged) NewName(entry, settings, lines) }
            }
            if (columns.size) {
                val size = if (entry.item.isDirectory) "" else SizeFormatter.format(entry.item.sizeBytes, settings.sizeFormat)
                Detail(size, SizeColumn, TextAlign.End)
            }
            if (columns.modified) {
                Detail(DateFormatter.localDateTime(entry.item.lastModifiedMillis, settings.dateStyle), DateColumn, TextAlign.Start)
            }
            if (actions != null) RowMenu(entry, actions, visible = hovered || actions.alwaysShowMenu)
        }
        entry.change?.let { Note(Icons.Rounded.Event, describe(it, settings), colors.primary, noteIndent) }
        for (issue in entry.issues) {
            val blocking = issue.severity == IssueSeverity.BLOCKING
            val color = if (blocking) colors.error else LocalDiffColors.current.warningFg
            Note(if (blocking) Icons.Rounded.ErrorOutline else Icons.Rounded.WarningAmber, issue.message, color, noteIndent)
        }
    }
}

/** A line below the names of a row. */
@Composable
private fun Note(icon: ImageVector, text: String, color: Color, indent: Dp) = Row(
    modifier = Modifier.padding(start = indent),
    horizontalArrangement = Arrangement.spacedBy(5.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(icon, null, Modifier.size(14.dp), tint = color)
    Text(text, style = MaterialTheme.typography.bodySmall, color = color)
}

private fun describe(change: StateChange, settings: AppSettings): String = listOfNotNull(
    change.modifiedMillis?.let { BatchStrings.newDate(DateFormatter.localDateTime(it, settings.dateStyle)) },
    change.createdMillis?.let { BatchStrings.newCreated(DateFormatter.localDateTime(it, settings.dateStyle)) },
    change.readOnly?.let { "${BatchStrings.READ_ONLY}: ${if (it) BatchStrings.ON else BatchStrings.OFF}" },
    change.hidden?.let { "${BatchStrings.HIDDEN}: ${if (it) BatchStrings.ON else BatchStrings.OFF}" },
).joinToString(", ")

@Composable
internal fun ItemIcon(item: FileItem, size: Dp = LocalUi.current.tile) {
    val ui = LocalUi.current
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val kind = remember(item.name, item.isDirectory) { FileKind.of(item) }
    val (background, foreground) = remember(kind, dark) { kindColors(kind.hue, dark) }
    Box(
        modifier = Modifier.size(size).background(background, ui.shapes.tile(size)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(kind.icon, null, Modifier.size(size * 0.62f), tint = foreground)
    }
}

@Composable
private fun Detail(text: String, width: Dp, align: TextAlign) = Text(
    text = text,
    modifier = Modifier.width(width),
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    textAlign = align,
    maxLines = 1,
)

@Composable
private fun NewName(entry: PreviewItem, settings: AppSettings, lines: Int) = Row(
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Box(Modifier.weight(1f, fill = false)) { Name(entry.newDiff, settings, isSecondary = false, lines) }
    if (entry.isManual) Icon(Icons.Rounded.Edit, BatchStrings.EDITED, Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
}

@Composable
private fun Name(segments: List<DiffSegment>, settings: AppSettings, isSecondary: Boolean, lines: Int) {
    val diff = LocalDiffColors.current
    val filled = settings.changeHighlight == ChangeHighlight.FILLED
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text = diffText(segments, settings.changeHighlight, diff),
        modifier = if (!filled) Modifier else Modifier.drawBehind {
            val text = layout ?: return@drawBehind
            var start = 0
            for (segment in segments) {
                val end = start + segment.text.length
                if (segment.type != DiffType.UNCHANGED) {
                    highlight(text, start, end, if (segment.type == DiffType.ADDED) diff.addedBg else diff.removedBg)
                }
                start = end
            }
        },
        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = LocalUi.current.nameFont),
        color = if (isSecondary) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { layout = it },
    )
}

/** Marks a range of the text with a rounded background, which a text style cannot do. */
private fun DrawScope.highlight(text: TextLayoutResult, start: Int, end: Int, color: Color) {
    val margin = 1.5.dp.toPx()
    for (line in 0 until text.lineCount) {
        val from = maxOf(start, text.getLineStart(line))
        val to = minOf(end, text.getLineEnd(line, visibleEnd = true))
        if (from >= to) continue
        val first = text.getBoundingBox(from)
        val last = text.getBoundingBox(to - 1)
        val left = minOf(first.left, last.left) - margin
        val right = maxOf(first.right, last.right) + margin
        val top = text.getLineTop(line)
        drawRoundRect(color, Offset(left, top), Size(right - left, text.getLineBottom(line) - top), CornerRadius(5.dp.toPx()))
    }
}

private fun diffText(segments: List<DiffSegment>, highlight: ChangeHighlight, colors: DiffColors): AnnotatedString =
    buildAnnotatedString {
        for (segment in segments) {
            val added = segment.type == DiffType.ADDED
            if (segment.type == DiffType.UNCHANGED || highlight == ChangeHighlight.OFF) {
                append(segment.text)
                continue
            }
            val style = SpanStyle(
                color = if (added) colors.addedFg else colors.removedFg,
                fontWeight = if (added && highlight == ChangeHighlight.TEXT) FontWeight.SemiBold else null,
                textDecoration = if (added) null else TextDecoration.LineThrough,
            )
            withStyle(style) { append(segment.text) }
        }
    }

@Composable
private fun Progress(state: NameCraftUiState, controller: NameCraftController) {
    val running = state.takeIf { it.isScanning || it.isExecuting || it.detailsTotal > 0 }
    val shown = rememberLast(running)
    AnimatedVisibility(running != null, enter = Motion.unfold, exit = Motion.fold) {
        if (shown != null) Running(shown, controller)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Running(state: NameCraftUiState, controller: NameCraftController) {
    val isReading = state.detailsTotal > 0
    val s = LocalAppStrings.current
    val ui = LocalUi.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = ui.gap, end = ui.gap, top = ui.gap),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = when {
                    state.isPausing -> BatchStrings.PAUSING
                    state.isExecuting -> BatchStrings.running(state.executionKind, state.executionDone, state.executionTotal)
                    state.isScanning -> s.scanningLabel(state.scannedCount)
                    else -> BatchStrings.readingDetails(state.detailsDone, state.detailsTotal)
                },
                style = MaterialTheme.typography.bodySmall,
            )
            val bar = Modifier.fillMaxWidth()
            if (state.isExecuting || (isReading && !state.isScanning)) {
                val done = if (state.isExecuting) (state.executionDone + state.executionPart) / state.executionTotal.coerceAtLeast(1)
                else state.detailsDone.toFloat() / state.detailsTotal
                val smooth by animateFloatAsState(done.coerceIn(0f, 1f), Motion.calm())
                LinearWavyProgressIndicator(progress = { smooth.coerceIn(0f, 1f) }, modifier = bar)
            } else {
                LinearWavyProgressIndicator(bar)
            }
        }
        if (state.isScanning) AppButton(s.cancel, controller::cancelScan, kind = ButtonKind.PLAIN)
        if (state.isExecuting && state.canPause) {
            AppButton(BatchStrings.PAUSE, controller::pauseTransfer, kind = ButtonKind.PLAIN, enabled = !state.isPausing)
        }
    }
}

/** Stays until the user decides, since files may be waiting in two places. */
@Composable
private fun Unfinished(state: NameCraftUiState, controller: NameCraftController) {
    val waiting = state.unfinished?.takeIf { !state.isExecuting }
    val shown = rememberLast(waiting)
    AnimatedVisibility(waiting != null, enter = Motion.unfold, exit = Motion.fold) {
        if (shown != null) UnfinishedCard(shown, canGoOn = waiting != null && !state.isScanning, controller)
    }
}

@Composable
private fun UnfinishedCard(unfinished: UnfinishedTransfer, canGoOn: Boolean, controller: NameCraftController) {
    val ui = LocalUi.current
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = ui.gap)
            .clip(ui.shapes.card)
            .background(colors.secondaryContainer)
            .padding(horizontal = ui.inset, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            BatchStrings.unfinishedTitle(unfinished.kind, unfinished.destination),
            style = MaterialTheme.typography.titleSmall,
            color = colors.onSecondaryContainer,
        )
        Text(
            BatchStrings.unfinishedBody(unfinished.done, unfinished.total, unfinished.reason),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSecondaryContainer,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(ui.gap)) {
            AppButton(BatchStrings.CONTINUE, controller::continueTransfer, kind = ButtonKind.PRIMARY, enabled = canGoOn)
            AppButton(
                BatchStrings.STOP_HERE, controller::stopTransfer,
                kind = ButtonKind.PLAIN, enabled = canGoOn, plainColor = colors.onSecondaryContainer,
            )
        }
    }
}

@Composable
private fun ActionBar(state: NameCraftUiState, controller: NameCraftController, isWide: Boolean) {
    val s = LocalAppStrings.current
    val ui = LocalUi.current
    val button: @Composable () -> Unit = {
        val grow = if (isWide) Modifier else Modifier.fillMaxWidth()
        AnimatedContent(state.rulesRest, transitionSpec = { Motion.swap() }, contentAlignment = Alignment.CenterEnd) { isDone ->
            if (isDone) {
                AppButton(s.applyAgain, controller::reapplyRules, grow, enabled = state.isIdle, large = true)
            } else {
                AppButton(
                    text = BatchStrings.button(state.batchKind, state.summary.changedCount),
                    onClick = controller::requestRename,
                    modifier = grow,
                    kind = ButtonKind.PRIMARY,
                    enabled = state.canExecute,
                    large = true,
                )
            }
        }
    }
    if (isWide) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = ui.gap, top = ui.gap, bottom = ui.gap),
            horizontalArrangement = Arrangement.spacedBy(ui.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Status(state, controller, Modifier.weight(1f))
            button()
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = ui.gap),
            verticalArrangement = Arrangement.spacedBy(ui.gap),
        ) {
            Status(state, controller, Modifier.fillMaxWidth())
            button()
        }
    }
}

@Composable
private fun Status(state: NameCraftUiState, controller: NameCraftController, modifier: Modifier) {
    val s = LocalAppStrings.current
    val summary = state.summary
    val blocked = summary.blockingCount > 0
    Row(
        modifier = modifier.heightIn(min = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = when {
                state.rootRef == null -> ""
                state.rulesRest -> s.rulesAppliedHint
                blocked -> "${s.summaryConflicts(summary.blockingCount)}. ${s.blockingDisabledHint}"
                else -> listOfNotNull(
                    s.summaryTotal(summary.totalMatched),
                    s.willChange(summary.changedCount).takeIf { state.activeRules.isNotEmpty() || summary.changedCount > 0 },
                    BatchStrings.leftOut(summary.excludedCount).takeIf { summary.excludedCount > 0 },
                    s.warnings(summary.warningCount).takeIf { summary.warningCount > 0 },
                ).joinToString(", ")
            },
            modifier = Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.bodyMedium,
            color = if (blocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (state.issuesOnly || blocked || summary.warningCount > 0) {
            Text(
                text = if (state.issuesOnly) s.showAllItems else s.showIssuesOnly,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(role = Role.Button) { controller.setIssuesOnly(!state.issuesOnly) }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun StartScreen(state: NameCraftUiState, controller: NameCraftController) {
    val s = LocalAppStrings.current
    if (!state.platformInfo.canOpenFolders) {
        Message(Icons.Rounded.FolderOpen, BatchStrings.NO_FOLDERS, BatchStrings.NO_FOLDERS_HINT)
        return
    }
    Message(Icons.Rounded.FolderOpen, s.previewEmptyTitle, s.previewEmptySubtitle) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
            AppButton(s.openFolder, controller::openFolder, kind = ButtonKind.PRIMARY, icon = Icons.Rounded.FolderOpen, large = true)
            if (state.platformInfo.supportsFilePicking) AppButton(s.addFiles, controller::addFiles, large = true)
        }
        val hint = if (state.platformInfo.supportsDragAndDrop) s.emptyDropHint else state.platformInfo.restrictionNote
        if (hint != null) Hint(hint)
    }
}

@Composable
private fun NothingToShow(state: NameCraftUiState) {
    val s = LocalAppStrings.current
    if (state.summary.totalMatched == 0) Message(Icons.Rounded.Search, s.noItemsTitle, s.noItemsSubtitle)
    else Message(Icons.Rounded.Search, s.noChangesTitle, s.noChangesSubtitle)
}

@Composable
private fun Message(icon: ImageVector, title: String, body: String, extra: @Composable () -> Unit = {}) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = 420.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Emblem(icon, Modifier.padding(bottom = 10.dp))
            Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Hint(body)
            extra()
        }
    }
}

@Composable
private fun Hint(text: String) = Text(
    text = text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    textAlign = TextAlign.Center,
)

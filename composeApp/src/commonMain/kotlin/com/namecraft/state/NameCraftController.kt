package com.namecraft.state

import com.namecraft.APP_VERSION
import com.namecraft.engine.DateFormatter
import com.namecraft.engine.DetailsReader
import com.namecraft.engine.FilterEngine
import com.namecraft.engine.JournalRecovery
import com.namecraft.engine.LogRenameJournal
import com.namecraft.engine.NameList
import com.namecraft.engine.NameListMatch
import com.namecraft.engine.NaturalOrder
import com.namecraft.engine.PreviewPipeline
import com.namecraft.engine.RefRemapper
import com.namecraft.engine.RenameJournal
import com.namecraft.engine.RuleEngine
import com.namecraft.engine.TargetFolders
import com.namecraft.engine.TransferJob
import com.namecraft.engine.TransferJournal
import com.namecraft.engine.TransferKind
import com.namecraft.engine.TransferOperations
import com.namecraft.engine.TransferRecord
import com.namecraft.engine.TransferRun
import com.namecraft.engine.TransferRunner
import com.namecraft.engine.TwoPhaseRenameExecutor
import com.namecraft.engine.UpdateSource
import com.namecraft.i18n.BatchStrings
import com.namecraft.i18n.EnglishStrings
import com.namecraft.model.ActivityLogEntry
import com.namecraft.model.AppSettings
import com.namecraft.model.CaseRule
import com.namecraft.model.Destination
import com.namecraft.model.EditorMode
import com.namecraft.model.ExecutionResult
import com.namecraft.model.ExtensionRule
import com.namecraft.model.FileChanges
import com.namecraft.model.FileDetails
import com.namecraft.model.FileItem
import com.namecraft.model.FolderPlan
import com.namecraft.model.InsertRule
import com.namecraft.model.LogLevel
import com.namecraft.model.NumberScope
import com.namecraft.model.NumberingRule
import com.namecraft.model.PartRule
import com.namecraft.model.ScriptRule
import com.namecraft.model.PresetBundle
import com.namecraft.model.PreviewItem
import com.namecraft.model.PreviewSummary
import com.namecraft.model.RegexRule
import com.namecraft.model.RemoveRule
import com.namecraft.model.RenameRule
import com.namecraft.model.RenameTarget
import com.namecraft.model.ReplaceRule
import com.namecraft.model.RulePreset
import com.namecraft.model.SavedSession
import com.namecraft.model.SimpleConfig
import com.namecraft.model.SortKey
import com.namecraft.model.TakenNamePolicy
import com.namecraft.model.ThemeMode
import com.namecraft.model.TimeSource
import com.namecraft.model.Transfer
import com.namecraft.model.TransferMode
import com.namecraft.model.TrimCleanRule
import com.namecraft.model.UiDensity
import com.namecraft.model.UndoBatch
import com.namecraft.model.with
import com.namecraft.model.withCollapsed
import com.namecraft.model.withEnabled
import com.namecraft.model.withId
import com.namecraft.platform.AppendLog
import com.namecraft.platform.FilesWithSamples
import com.namecraft.platform.HttpReply
import com.namecraft.platform.PickedSource
import com.namecraft.platform.PlatformFileSystem
import com.namecraft.platform.PlatformInfo
import com.namecraft.platform.PlatformKind
import com.namecraft.platform.PlatformStorage
import com.namecraft.platform.SAMPLE_ROOT
import com.namecraft.platform.UpdateInstaller
import com.namecraft.platform.currentTimeMillis
import com.namecraft.platform.isSampleRef
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class RuleKind {
    REPLACE,
    REGEX,
    INSERT,
    REMOVE,
    CASE,
    NUMBERING,
    EXTENSION,
    TRIM_CLEAN,
    PART,
    SCRIPT,
}

/** What slides in from the right, one at a time. */
enum class SidePanel { APPEARANCE, SETTINGS, ACTIVITY }

enum class BannerKind { INFO, DONE, PROBLEM }

data class NameCraftUiState(
    val platformInfo: PlatformInfo,
    val rootRef: String? = null,
    val rootLabel: String? = null,
    val allItems: List<FileItem> = emptyList(),
    /** Set when individual items were picked; rescans then stay limited to these. */
    val selectionRefs: List<String>? = null,
    val occupiedNames: Map<String, Set<String>> = emptyMap(),
    val sourceNote: String? = null,
    val canRenameFolders: Boolean = true,
    val canTransfer: Boolean = true,
    val canMoveAway: Boolean = true,
    /** Ids of items the user unchecked. */
    val excluded: Set<String> = emptySet(),
    /** Names typed by the user, by item id. They win over the rules. */
    val manualNames: Map<String, String> = emptyMap(),
    /** Item ids in the order the user dragged them into; null while the list sorts itself. */
    val manualOrder: List<String>? = null,
    val transfer: Transfer = Transfer(),
    val fileChanges: FileChanges = FileChanges(),
    val settings: AppSettings = AppSettings(),
    val filterQuery: String = "",
    val target: RenameTarget = RenameTarget.FILES_ONLY,
    val editorMode: EditorMode = EditorMode.SIMPLE,
    val simpleConfig: SimpleConfig = SimpleConfig(),
    val advancedRules: List<RenameRule> = emptyList(),
    val presets: List<RulePreset> = emptyList(),
    val activePresetId: String? = null,
    val previewItems: List<PreviewItem> = emptyList(),
    val summary: PreviewSummary = PreviewSummary(),
    /** True while [previewItems] does not reflect the current rules, filter or items yet. */
    val isPreviewStale: Boolean = false,
    /** Counts the changes that outdate the preview, so a late result of an earlier one is recognized. */
    val previewRequest: Int = 0,
    /**
     * True after a rename until the rules change or other items are loaded. The rules rest so that
     * a second click cannot add the same prefix twice.
     */
    val rulesApplied: Boolean = false,
    val issuesOnly: Boolean = false,
    val isScanning: Boolean = false,
    val scannedCount: Int = 0,
    /** Files whose photo or music details are being read for the preview. */
    val detailsDone: Int = 0,
    val detailsTotal: Int = 0,
    val isExecuting: Boolean = false,
    val executionDone: Int = 0,
    val executionTotal: Int = 0,
    /** How far the item at hand is, for those that take a while. */
    val executionPart: Float = 0f,
    /** What is running; null for an undo. */
    val executionKind: BatchKind? = null,
    val canPause: Boolean = false,
    val isPausing: Boolean = false,
    /** A transfer that was paused or interrupted. Nothing else is done until it goes on or is ended. */
    val unfinished: UnfinishedTransfer? = null,
    val undoStack: List<UndoBatch> = emptyList(),
    val activityLog: List<ActivityLogEntry> = emptyList(),
    val sidePanel: SidePanel? = null,
    /** The item the user looks into, beside the list. */
    val viewedId: String? = null,
    /** True while the user is asked whether to go ahead with the rename. */
    val isConfirmingRename: Boolean = false,
    val statusBanner: String? = null,
    val bannerOffersUndo: Boolean = false,
    val bannerKind: BannerKind = BannerKind.INFO,
    val presetError: String? = null,
) {
    val includeSubfolders: Boolean get() = settings.includeSubfolders
    val includeHidden: Boolean get() = settings.includeHidden
    val changedOnly: Boolean get() = settings.changedOnly

    /** What is really renamed; [target] keeps the choice for the next folder. */
    val activeTarget: RenameTarget
        get() = if (canRenameFolders && activeTransfer == null) target else RenameTarget.FILES_ONLY

    /** Where the items go, when they do. Rests after a batch, like the rules. */
    val activeTransfer: Destination?
        get() = transfer.destination?.takeIf {
            settings.allowTransfer && canTransfer && !rulesApplied && transfer.mode in transferModes && transfer.mode != TransferMode.NONE
        }?.let {
            it.copy(
                folders = transfer.folders,
                template = transfer.template,
                canStay = transfer.mode == TransferMode.MOVE && it.openedAs != null && it.openedAs == rootRef,
            )
        }

    /** What has to be known about the files, for their names and for the folders they go to. */
    val templates: List<RenameRule>
        get() = activeRules + listOfNotNull(
            activeTransfer?.takeIf { it.folders == FolderPlan.TEMPLATE }?.let { InsertRule("folders", text = it.template) },
        )

    val transferModes: List<TransferMode>
        get() = TransferMode.entries.filter { it != TransferMode.MOVE || canMoveAway }

    val hasSamples: Boolean get() = rootRef == SAMPLE_ROOT

    val activeFileChanges: FileChanges
        get() = if (settings.allowFileChanges && !hasSamples && !rulesApplied) fileChanges else FileChanges()

    val activeRules: List<RenameRule>
        get() = when (editorMode) {
            EditorMode.SIMPLE -> simpleConfig.toRules()
            EditorMode.ADVANCED -> advancedRules
        }

    val visiblePreviewItems: List<PreviewItem> by lazy {
        when {
            issuesOnly && (summary.blockingCount > 0 || summary.warningCount > 0) ->
                previewItems.filter { it.issues.isNotEmpty() }
            // Unchecked items stay in sight, so that they can be checked again.
            changedOnly && !rulesRest -> previewItems.filter { it.isAffected || it.hasBlockingIssue || it.isExcluded }
            settings.groupChanged && !rulesRest && manualOrder == null ->
                previewItems.partition { it.isAffected || it.hasBlockingIssue }.let { (changed, rest) -> changed + rest }
            else -> previewItems
        }
    }

    /** True while there is nothing to do, because the rules have run and no name was typed since. */
    val rulesRest: Boolean get() = rulesApplied && manualNames.isEmpty()

    fun withOutdatedPreview() = copy(isPreviewStale = true, previewRequest = previewRequest + 1)

    /** Nothing is running or waiting that has to come first. */
    val isIdle: Boolean get() = !isScanning && !isExecuting && unfinished == null

    val canExecute: Boolean
        get() = isIdle &&
            !rulesRest &&
            summary.changedCount > 0 &&
            summary.blockingCount == 0
}

data class UnfinishedTransfer(
    val kind: TransferKind,
    val done: Int,
    val total: Int,
    val destination: String,
    /** Why it stopped, when it was not the user. */
    val reason: String? = null,
    /** It was not the user who stopped it, so that it may go on without them. */
    val goesOnByItself: Boolean = false,
)

/** What the main button does. */
enum class BatchKind { RENAME, COPY, MOVE, CHANGE }

val NameCraftUiState.batchKind: BatchKind
    get() = when {
        activeTransfer != null -> if (transfer.mode == TransferMode.COPY) BatchKind.COPY else BatchKind.MOVE
        previewItems.none { it.isChanged } && previewItems.any { it.change != null } -> BatchKind.CHANGE
        else -> BatchKind.RENAME
    }

class NameCraftController(
    private val scope: CoroutineScope,
    fileSystem: PlatformFileSystem,
    private val storage: PlatformStorage,
    updateSource: UpdateSource = UpdateSource(),
    updateInstaller: UpdateInstaller? = null,
    initialSource: (suspend (Boolean, (Int) -> Unit) -> PickedSource?)? = null,
    httpGet: suspend (url: String) -> HttpReply = { com.namecraft.platform.httpGet(it) },
) {
    val fileSystem = FilesWithSamples(fileSystem)

    val updates = UpdateChecker(
        scope, storage, APP_VERSION, isWeb = fileSystem.info.kind == PlatformKind.WEB, updateSource, updateInstaller, httpGet,
    )

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
        // An option this version does not know falls back to its default.
        coerceInputValues = true
    }

    private val compactJson = Json { ignoreUnknownKeys = true }

    /** Fingers need larger targets than a mouse. */
    private val defaultSettings = AppSettings(
        density = if (fileSystem.info.kind == PlatformKind.ANDROID) UiDensity.SPACIOUS else UiDensity.COMFORTABLE,
    )

    private val _state = MutableStateFlow(
        NameCraftUiState(platformInfo = fileSystem.info, settings = defaultSettings)
    )
    val state: StateFlow<NameCraftUiState> = _state.asStateFlow()

    @Volatile
    private var scanGeneration = 0
    private var scanJob: Job? = null
    private var requestedSource = initialSource
    private var subfoldersBeforeRescan: Boolean? = null
    private var previewJob: Job? = null
    private var sessionJob: Job? = null
    private var ruleIdCounter = 1L

    /** A batch started right after launch waits for the recovery, which still holds the journal. */
    private val recovery = Mutex()

    /** Done once it is known whether an earlier run has left something behind. */
    private val isReady = CompletableDeferred<Unit>()

    /** Whether the pause under way is the wish of the user. */
    @Volatile
    private var isPausedByUser = false

    init {
        loadPersistedState()
        if (fileSystem.info.forgetsFiles) {
            scope.launch { withContext(Dispatchers.Default) { lookForTransfer() } }
        } else {
            scope.launch {
                withContext(Dispatchers.Default) {
                    recoverInterruptedBatch()
                    lookForTransfer()
                }
                openAtStartup()
            }
        }
    }

    private suspend fun lookForTransfer() = try {
        findUnfinishedTransfer()
        goOnByItself()
    } finally {
        isReady.complete(Unit)
    }

    private fun loadPersistedState() {
        storage.readText(KEY_SETTINGS)?.let { raw ->
            runCatching { json.decodeFromString<AppSettings>(raw) }.getOrNull()?.let { saved ->
                _state.update { it.copy(settings = saved.sanitized()) }
            }
        }

        if (_state.value.settings.restoreRules) {
            readSession()?.let { session ->
                _state.update {
                    it.copy(
                        editorMode = session.editorMode,
                        simpleConfig = session.simpleConfig,
                        advancedRules = session.advancedRules,
                    )
                }
            }
        }

        storage.readText(KEY_PRESETS)?.let { raw ->
            val bundle = runCatching { json.decodeFromString<PresetBundle>(raw) }.getOrNull()
            if (bundle != null) {
                _state.update { it.copy(presets = bundle.presets) }
            } else {
                // The next save would overwrite the unreadable file; keep a copy of it.
                storage.writeText(KEY_PRESETS_BACKUP, raw)
                showBanner("Saved presets could not be read. A copy was kept as $KEY_PRESETS_BACKUP.")
            }
        }

        // An older history would point at nothing.
        if (fileSystem.info.forgetsFiles) return
        storage.readText(KEY_UNDO)?.let { raw ->
            runCatching { json.decodeFromString<List<UndoBatch>>(raw) }.getOrNull()?.let { history ->
                _state.update { it.copy(undoStack = history) }
            }
        }
    }

    /** Applies and stores a change to the settings, and refreshes whatever depends on it. */
    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val before = _state.value.settings
        val after = transform(before).sanitized()
        if (after == before) return
        _state.update { it.copy(settings = after) }
        storage.writeText(KEY_SETTINGS, json.encodeToString(after))

        if (!after.restoreRules && !after.reopenLastFolder) {
            if (before.restoreRules || before.reopenLastFolder) storage.writeText(KEY_SESSION, "{}")
        } else if (after.restoreRules != before.restoreRules || after.reopenLastFolder != before.reopenLastFolder) {
            persistSession()
        }

        val reordered = sortFields(after) != sortFields(before)
        if (reordered) {
            _state.update {
                it.copy(allItems = it.allItems.sortedWith(NaturalOrder.fileItems(after)), manualOrder = null).withOutdatedPreview()
            }
        }
        val namesAffected = after.takenNames != before.takenNames || after.copySuffix != before.copySuffix || after.keepMatching != before.keepMatching ||
            after.includeHidden != before.includeHidden || after.allowTransfer != before.allowTransfer ||
            after.allowFileChanges != before.allowFileChanges
        if (reordered || namesAffected) schedulePreview(immediate = true)
    }

    private fun sortFields(s: AppSettings) = listOf(s.sortKey, s.sortDescending, s.naturalSort, s.foldersFirst)

    fun resetSettings() = updateSettings { it.withDefaultBehavior(defaultSettings) }

    fun resetAppearance() = updateSettings { it.withLookOf(defaultSettings) }

    /** The side shows one thing at a time, so a panel takes the place of a file and the other way round. */
    fun openPanel(panel: SidePanel?) = _state.update { it.copy(sidePanel = panel, viewedId = it.viewedId.takeIf { panel == null }) }

    /** Shows what is in the item [id], or nothing any more. */
    fun view(id: String?) = _state.update { it.copy(viewedId = id, sidePanel = it.sidePanel.takeIf { id == null }) }

    fun closeSide() = _state.update { it.copy(sidePanel = null, viewedId = null) }

    /** Goes on to the item [step] rows further down the list. */
    fun viewNext(step: Int) = _state.update { state ->
        val items = state.visiblePreviewItems
        val index = items.indexOfFirst { it.item.id == state.viewedId }
        // One that a filter has hidden meanwhile has no neighbors, so start over.
        val next = if (index < 0) 0 else (index + step).coerceIn(items.indices)
        state.copy(viewedId = items.getOrNull(next)?.item?.id ?: state.viewedId)
    }

    /** For buttons and shortcuts that open a panel and close it again. */
    fun togglePanel(panel: SidePanel) = openPanel(panel.takeIf { state.value.sidePanel != it })

    /** Moves the interface size by [steps]; 0 returns to 100 %. */
    fun zoom(steps: Int) = updateSettings { current ->
        val sizes = AppSettings.ZOOM_STEPS
        val nearest = sizes.indices.minBy { kotlin.math.abs(sizes[it] - current.zoomPercent) }
        current.copy(zoomPercent = if (steps == 0) 100 else sizes[(nearest + steps).coerceIn(sizes.indices)])
    }

    /** Sorts by [key], or flips the direction when it already is the sort column. */
    fun sortBy(key: SortKey) {
        val current = _state.value
        if (current.manualOrder != null && current.settings.sortKey == key) setManualOrder(false)
        else updateSettings {
            if (it.sortKey == key) it.copy(sortDescending = !it.sortDescending) else it.copy(sortKey = key, sortDescending = false)
        }
    }

    /** Lets the user drag items into place, starting from the order on screen. */
    fun setManualOrder(enabled: Boolean) {
        _state.update { state ->
            if (enabled) state.copy(manualOrder = state.allItems.map { it.id })
            else state.copy(manualOrder = null, allItems = state.allItems.sortedWith(NaturalOrder.fileItems(state.settings)))
        }
        schedulePreview(immediate = true)
    }

    /** Puts the item [id] in the place of the item [targetId]. */
    fun moveItem(id: String, targetId: String) {
        if (_state.value.isExecuting) return
        _state.update { state ->
            val items = state.allItems.moved(id, targetId) { it.id } ?: return@update state
            state.copy(
                allItems = items,
                // Moves on screen at once; the new numbers follow a moment later.
                previewItems = state.previewItems.moved(id, targetId) { it.item.id } ?: state.previewItems,
                manualOrder = items.map { it.id },
            ).withOutdatedPreview()
        }
        schedulePreview()
    }

    private fun <T> List<T>.moved(id: String, targetId: String, idOf: (T) -> String): List<T>? {
        val from = indexOfFirst { idOf(it) == id }
        val to = indexOfFirst { idOf(it) == targetId }
        if (from < 0 || to < 0 || from == to) return null
        return toMutableList().apply { add(to, removeAt(from)) }
    }

    fun setIncluded(id: String, included: Boolean) {
        _state.update { it.copy(excluded = if (included) it.excluded - id else it.excluded + id) }
        schedulePreview(immediate = true)
    }

    /** Checks or unchecks everything the filter shows. */
    fun setAllIncluded(included: Boolean) {
        _state.update { state ->
            val shown = state.previewItems.map { it.item.id }.toSet()
            state.copy(excluded = if (included) state.excluded - shown else state.excluded + shown)
        }
        schedulePreview(immediate = true)
    }

    /** Gives one item a name of its own; null hands it back to the rules. */
    fun setManualName(id: String, name: String?) {
        _state.update {
            it.copy(
                manualNames = if (name.isNullOrBlank()) it.manualNames - id else it.manualNames + (id to name.trim()),
                excluded = it.excluded - id,
            )
        }
        schedulePreview(immediate = true)
    }

    fun clearManualNames() {
        _state.update { it.copy(manualNames = emptyMap()) }
        schedulePreview(immediate = true)
    }

    private fun NameCraftUiState.listedItems() = previewItems.filterNot { it.isExcluded }.map { it.item }

    /** What [text] would do, for a look before it is applied. */
    fun matchNameList(text: String, keepExtensions: Boolean): NameListMatch =
        NameList.match(text, _state.value.listedItems(), keepExtensions)

    fun applyNameList(match: NameListMatch) {
        _state.update { it.copy(manualNames = it.manualNames + match.names) }
        schedulePreview(immediate = true)
    }

    fun copyCurrentNames() = copyText(_state.value.listedItems().joinToString("\n") { it.name })

    fun setTransferMode(mode: TransferMode) {
        _state.update { it.copy(transfer = it.transfer.copy(mode = mode), rulesApplied = false).withOutdatedPreview() }
        if (mode != TransferMode.NONE && _state.value.transfer.destination == null) pickDestination()
        schedulePreview(immediate = true)
    }

    fun setFolderPlan(plan: FolderPlan) = updateTransfer { it.copy(folders = plan) }

    fun setFolderTemplate(template: String) = updateTransfer { it.copy(template = template) }

    private fun updateTransfer(change: (Transfer) -> Transfer) {
        _state.update { it.copy(transfer = change(it.transfer), rulesApplied = false) }
        schedulePreview()
    }

    private suspend fun openedFolder(transfers: TransferOperations): Destination? {
        val snap = _state.value
        val ref = transfers.folderRef(snap.rootRef ?: return null)
        return Destination(ref, snap.rootLabel ?: "", transfers.namesIn(ref) ?: error("This folder cannot be read"))
    }

    /** With [opened], the folder that is open is the destination, too. */
    fun pickDestination(opened: Boolean = false) {
        val transfers = fileSystem.transfers ?: return
        scope.launch {
            try {
                val picked = (if (opened) openedFolder(transfers) else transfers.pickDestination())?.let { picked ->
                    val root = _state.value.rootRef?.takeIf { _state.value.canMoveAway }
                    if (root != null && transfers.folderRef(root) == picked.ref) picked.copy(openedAs = root) else picked
                }
                _state.update {
                    when {
                        // In one step, so that nobody sees the new folder next to a preview that does not know it.
                        picked != null -> it.copy(transfer = it.transfer.copy(destination = picked), rulesApplied = false).withOutdatedPreview()
                        it.transfer.destination == null -> it.copy(transfer = Transfer())
                        else -> it
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                showBanner(e.message ?: "The folder cannot be used")
            }
            schedulePreview(immediate = true)
        }
    }

    fun updateFileChanges(transform: (FileChanges) -> FileChanges) {
        _state.update { it.copy(fileChanges = transform(it.fileChanges), rulesApplied = false) }
        schedulePreview()
    }

    private fun readSession(): SavedSession? =
        storage.readText(KEY_SESSION)?.let { runCatching { json.decodeFromString<SavedSession>(it) }.getOrNull() }

    /** Stores only what the user asked to have back at the next start. */
    private fun persistSession() {
        val s = _state.value
        if (fileSystem.info.forgetsFiles && !s.settings.restoreRules) return
        if (!s.settings.restoreRules && !s.settings.reopenLastFolder) return
        // Individually picked items are not a folder that could be opened again.
        val reopens = s.settings.reopenLastFolder && s.selectionRefs == null
        // The samples do not take the place of the last real folder.
        val earlier = if (reopens && s.hasSamples) readSession() else null
        val folder = if (!reopens) null else if (s.hasSamples) earlier?.rootRef else s.rootRef
        val rules = s.settings.restoreRules
        val session = SavedSession(
            rootRef = folder,
            rootLabel = if (folder == null) null else if (s.hasSamples) earlier?.rootLabel else s.rootLabel,
            editorMode = if (rules) s.editorMode else EditorMode.SIMPLE,
            simpleConfig = if (rules) s.simpleConfig else SimpleConfig(),
            advancedRules = if (rules) s.advancedRules else emptyList(),
        )
        storage.writeText(KEY_SESSION, json.encodeToString(session))
    }

    private fun openAtStartup() {
        val snapshot = _state.value
        if (snapshot.isExecuting) return
        val requested = requestedSource
        requestedSource = null
        if (snapshot.rootRef != null || snapshot.isScanning) return
        if (requested != null) {
            launchScan("Failed to open the folder", keepBanner = true) { progress ->
                requested(snapshot.includeSubfolders, progress) ?: error("The folder cannot be found")
            }
            return
        }
        if (!snapshot.settings.reopenLastFolder) return
        val session = readSession() ?: return
        val rootRef = session.rootRef ?: return
        // Startup may just have offered to restore an interrupted batch; keep that message.
        launchScan(currentStrings().lastFolderMissing, keepBanner = true) { onProgress ->
            val items = fileSystem.scanRoot(rootRef, _state.value.includeSubfolders, onProgress)
            // The folder may be gone or on a drive that is not connected.
            if (items.isEmpty()) null else PickedSource(rootRef, session.rootLabel ?: rootRef, items)
        }
    }

    private fun persistPresets() {
        val bundle = PresetBundle(version = 1, presets = _state.value.presets)
        storage.writeText(KEY_PRESETS, json.encodeToString(bundle))
    }

    private fun persistUndoHistory(): Boolean =
        fileSystem.info.forgetsFiles ||
            storage.writeText(KEY_UNDO, compactJson.encodeToString(_state.value.undoStack.filterNot { it.isOfSamples }))

    private fun showBanner(message: String, offersUndo: Boolean = false, kind: BannerKind = BannerKind.PROBLEM) {
        _state.update { it.copy(statusBanner = message, bannerOffersUndo = offersUndo, bannerKind = kind) }
    }

    private fun currentStrings() = EnglishStrings

    /** Opens the samples, or starts them over. */
    fun openSamples() {
        if (_state.value.isExecuting) return
        // The samples start over; what was renamed elsewhere can still be undone.
        _state.update { state ->
            state.copy(undoStack = state.undoStack.filterNot { it.isOfSamples })
        }
        launchScan("Failed to load the samples") {
            fileSystem.openSamples(_state.value.includeSubfolders)
        }
    }

    fun openFolder() = launchScan("Failed to scan folder") { onProgress ->
        fileSystem.pickDirectory(_state.value.includeSubfolders, onProgress)
    }

    fun addFiles() = launchScan("Failed to read files") { onProgress ->
        fileSystem.pickFiles(_state.value.includeSubfolders, onProgress)
    }

    /** Loads items from a platform-specific source such as drag and drop. */
    fun loadSource(load: suspend (includeSubfolders: Boolean, onProgress: (Int) -> Unit) -> PickedSource?) =
        launchScan("Failed to read dropped items") { onProgress ->
            load(_state.value.includeSubfolders, onProgress)
        }

    /** Runs [load] as the only active scan. Results and errors of a superseded scan are ignored. */
    private fun launchScan(
        fallbackError: String,
        keepBanner: Boolean = false,
        load: suspend (onProgress: (Int) -> Unit) -> PickedSource?,
    ) {
        if (_state.value.isExecuting) return
        scanJob?.cancel()
        val generation = ++scanGeneration
        _state.update { it.copy(isScanning = true, scannedCount = 0, statusBanner = if (keepBanner) it.statusBanner else null) }
        scanJob = scope.launch {
            try {
                val picked = load { count ->
                    if (generation == scanGeneration) _state.update { it.copy(scannedCount = count) }
                }
                if (generation != scanGeneration) return@launch
                if (picked != null) applySource(picked) else _state.update { it.copy(isScanning = false) }
            } catch (e: CancellationException) {
                if (generation == scanGeneration) _state.update { it.copy(isScanning = false) }
                throw e
            } catch (e: Throwable) {
                if (generation != scanGeneration) return@launch
                _state.update { it.copy(isScanning = false) }
                showBanner(e.message ?: fallbackError)
            }
        }
    }

    private fun applySource(source: PickedSource) {
        subfoldersBeforeRescan = null
        // The same folder again, only with or without its subfolders, keeps what was done to its items.
        val isSame = source.rootRef == _state.value.rootRef && source.selectionRefs == _state.value.selectionRefs
        if (!isSame) _state.update { it.copy(excluded = emptySet(), manualNames = emptyMap(), manualOrder = null, viewedId = null) }
        val items = source.items.arranged()
        _state.update {
            it.copy(
                rootRef = source.rootRef,
                rootLabel = source.label,
                allItems = items,
                selectionRefs = source.selectionRefs,
                occupiedNames = source.occupiedNames,
                sourceNote = source.note,
                canRenameFolders = source.canRenameFolders,
                canTransfer = source.canTransfer,
                canMoveAway = source.canMoveAway,
                isScanning = false,
                scannedCount = items.size,
                rulesApplied = false,
                issuesOnly = false,
                // Together with the items, so nobody sees them next to the previous preview.
            ).withOutdatedPreview()
        }
        schedulePreview(immediate = true)
        persistSession()
    }

    private fun List<FileItem>.arranged(): List<FileItem> {
        val state = _state.value
        val sorted = distinctBy { it.id }.sortedWith(NaturalOrder.fileItems(state.settings))
        val places = state.manualOrder?.withIndex()?.associate { it.value to it.index } ?: return sorted
        return sorted.sortedBy { places[it.id] ?: Int.MAX_VALUE }
    }

    fun cancelScan() {
        scanJob?.cancel()
        val previous = subfoldersBeforeRescan
        subfoldersBeforeRescan = null
        _state.update { it.copy(isScanning = false) }
        if (previous != null) updateSettings { it.copy(includeSubfolders = previous) }
    }

    fun setIncludeSubfolders(enabled: Boolean) {
        val before = _state.value
        if (before.isExecuting) return
        updateSettings { it.copy(includeSubfolders = enabled) }
        if (before.rootRef == null) return
        val firstChange = subfoldersBeforeRescan ?: before.includeSubfolders
        launchScan("Rescan failed") { onProgress -> rescanCurrentSource(onProgress) }
        subfoldersBeforeRescan = firstChange
    }

    /** Re-reads exactly what was loaded: the folder, or only the individually picked items. */
    private suspend fun rescanCurrentSource(onProgress: (Int) -> Unit = {}): PickedSource? {
        val snap = _state.value
        val rootRef = snap.rootRef ?: return null
        val label = snap.rootLabel ?: ""
        val selection = snap.selectionRefs ?: return PickedSource(
            rootRef = rootRef,
            label = label,
            items = fileSystem.scanRoot(rootRef, snap.includeSubfolders, onProgress),
            note = snap.sourceNote,
            canRenameFolders = snap.canRenameFolders,
            canTransfer = snap.canTransfer,
            canMoveAway = snap.canMoveAway,
        )
        return fileSystem.scanSelection(selection, snap.includeSubfolders, onProgress)
            ?: PickedSource(rootRef, label, emptyList(), selectionRefs = selection)
    }

    fun setIncludeHidden(enabled: Boolean) = updateSettings { it.copy(includeHidden = enabled) }

    fun setChangedOnly(enabled: Boolean) = updateSettings { it.copy(changedOnly = enabled) }

    fun setIssuesOnly(enabled: Boolean) {
        _state.update { it.copy(issuesOnly = enabled) }
    }

    /** Lets the same rules run again on names they already changed. */
    fun reapplyRules() {
        _state.update { it.copy(rulesApplied = false) }
        schedulePreview(immediate = true)
    }

    fun setFilterQuery(query: String) {
        _state.update { it.copy(filterQuery = query) }
        schedulePreview()
    }

    fun setTarget(target: RenameTarget) {
        _state.update { it.copy(target = target) }
        schedulePreview(immediate = true)
    }

    fun setEditorMode(mode: EditorMode) {
        _state.update { it.copy(editorMode = mode, rulesApplied = it.rulesApplied && it.editorMode == mode) }
        schedulePreview(immediate = true)
    }

    fun updateSimpleConfig(transform: (SimpleConfig) -> SimpleConfig) {
        _state.update { it.copy(simpleConfig = transform(it.simpleConfig), rulesApplied = false) }
        schedulePreview()
    }

    fun clearCurrentRules() {
        _state.update {
            when (it.editorMode) {
                EditorMode.SIMPLE -> it.copy(simpleConfig = SimpleConfig(), rulesApplied = false)
                EditorMode.ADVANCED -> it.copy(advancedRules = emptyList(), activePresetId = null, rulesApplied = false)
            }
        }
        schedulePreview(immediate = true)
    }

    fun addRule(kind: RuleKind) {
        val id = "rule_${currentTimeMillis()}_${ruleIdCounter++}"
        val newRule: RenameRule = when (kind) {
            RuleKind.REPLACE -> ReplaceRule(id = id)
            RuleKind.REGEX -> RegexRule(id = id)
            RuleKind.INSERT -> InsertRule(id = id)
            RuleKind.REMOVE -> RemoveRule(id = id)
            RuleKind.CASE -> CaseRule(id = id)
            RuleKind.NUMBERING -> NumberingRule(id = id)
            RuleKind.EXTENSION -> ExtensionRule(id = id)
            RuleKind.TRIM_CLEAN -> TrimCleanRule(id = id)
            RuleKind.PART -> PartRule(id = id)
            RuleKind.SCRIPT -> ScriptRule(id = id)
        }
        _state.update { it.copy(advancedRules = it.advancedRules + newRule, rulesApplied = false) }
        schedulePreview(immediate = true)
    }

    fun updateRule(updated: RenameRule) {
        _state.update { state ->
            state.copy(
                advancedRules = state.advancedRules.map { if (it.id == updated.id) updated else it },
                rulesApplied = false,
            )
        }
        schedulePreview()
    }

    fun toggleRuleEnabled(id: String) {
        _state.update { state ->
            state.copy(
                advancedRules = state.advancedRules.map {
                    if (it.id == id) it.withEnabled(!it.enabled) else it
                },
                rulesApplied = false,
            )
        }
        schedulePreview(immediate = true)
    }

    fun toggleRuleCollapsed(id: String) {
        _state.update { state ->
            state.copy(
                advancedRules = state.advancedRules.map {
                    if (it.id == id) it.withCollapsed(!it.collapsed) else it
                }
            )
        }
    }

    fun moveRule(id: String, delta: Int) {
        _state.update { state ->
            val list = state.advancedRules.toMutableList()
            val idx = list.indexOfFirst { it.id == id }
            if (idx < 0) return@update state
            val targetIdx = (idx + delta).coerceIn(0, list.lastIndex)
            if (idx == targetIdx) return@update state
            val item = list.removeAt(idx)
            list.add(targetIdx, item)
            state.copy(advancedRules = list, rulesApplied = false)
        }
        schedulePreview(immediate = true)
    }

    fun removeRule(id: String) {
        _state.update { state ->
            state.copy(advancedRules = state.advancedRules.filterNot { it.id == id }, rulesApplied = false)
        }
        schedulePreview(immediate = true)
    }

    fun savePreset(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val rules = _state.value.advancedRules
        val preset = RulePreset(
            id = "preset_${currentTimeMillis()}_${ruleIdCounter++}",
            name = trimmed,
            rules = rules,
        )
        _state.update {
            it.copy(
                presets = it.presets + preset,
                activePresetId = preset.id,
                presetError = null,
            )
        }
        persistPresets()
    }

    fun loadPreset(id: String) {
        val preset = _state.value.presets.firstOrNull { it.id == id } ?: return
        _state.update {
            it.copy(
                editorMode = EditorMode.ADVANCED,
                advancedRules = preset.rules,
                rulesApplied = false,
                activePresetId = preset.id,
                presetError = null,
            )
        }
        schedulePreview(immediate = true)
    }

    fun renamePreset(id: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        _state.update { state ->
            state.copy(
                presets = state.presets.map { if (it.id == id) it.copy(name = trimmed) else it }
            )
        }
        persistPresets()
    }

    fun deletePreset(id: String) {
        _state.update { state ->
            state.copy(
                presets = state.presets.filterNot { it.id == id },
                activePresetId = if (state.activePresetId == id) null else state.activePresetId,
            )
        }
        persistPresets()
    }

    fun exportPresetsJson(): String {
        val bundle = PresetBundle(version = 1, presets = _state.value.presets)
        return json.encodeToString(bundle)
    }

    fun importPresetsJson(raw: String): Result<Int> {
        return runCatching {
            val trimmed = raw.trim()
            val imported = if (trimmed.startsWith("[")) {
                json.decodeFromString<List<RulePreset>>(trimmed)
            } else {
                json.decodeFromString<PresetBundle>(trimmed).presets
            }
            val normalized = imported.map { p ->
                p.copy(
                    id = "preset_${currentTimeMillis()}_${ruleIdCounter++}",
                    // Rules are edited by id, so ids from elsewhere must not repeat.
                    rules = p.rules.map { it.withId("rule_${currentTimeMillis()}_${ruleIdCounter++}") },
                )
            }
            _state.update {
                it.copy(
                    presets = it.presets + normalized,
                    presetError = null,
                )
            }
            persistPresets()
            normalized.size
        }.onFailure { err ->
            _state.update { it.copy(presetError = err.message ?: "Invalid preset JSON") }
        }
    }

    fun setThemeMode(mode: ThemeMode) = updateSettings { it.copy(themeMode = mode) }

    /** Stores what is still pending; call before the app closes. */
    fun flush() = persistSession()

    fun dismissBanner() {
        _state.update { it.copy(statusBanner = null, bannerOffersUndo = false) }
    }

    fun copyText(text: String) {
        storage.copyToClipboard(text)
        showBanner(currentStrings().copiedToClipboard, kind = BannerKind.DONE)
    }

    fun formatActivityLogText(): String {
        val entries = _state.value.activityLog
        return entries.joinToString("\n") { e ->
            val date = DateFormatter.localIsoDate(e.timestampMillis)
            val time = DateFormatter.localTimeOfDay(e.timestampMillis)
            "[$date $time] [${e.level}] ${e.sourceName} -> ${e.targetName}: ${e.message}"
        }
    }

    fun clearActivityLog() {
        _state.update { it.copy(activityLog = emptyList()) }
    }

    /** Renames, or asks first when the user wants that. */
    fun requestRename() {
        val snapshot = _state.value
        if (!snapshot.canExecute) return
        if (snapshot.settings.confirmRename) _state.update { it.copy(isConfirmingRename = true) } else executeRename()
    }

    fun dismissRenameConfirmation() = _state.update { it.copy(isConfirmingRename = false) }

    fun executeRename() {
        _state.update { it.copy(isConfirmingRename = false) }
        val snapshot = _state.value
        if (!snapshot.canExecute) return
        if (snapshot.isPreviewStale) {
            // Only ever apply what the user has seen.
            showBanner(currentStrings().previewUpdating, kind = BannerKind.INFO)
            return
        }
        val changes = fileSystem.fileChanges
        val destination = snapshot.activeTransfer
        if (destination != null) {
            startTransfer(snapshot.batchKind, snapshot.summary.changedCount, snapshot) {
                TransferJob.of(
                    items = snapshot.previewItems,
                    destination = destination,
                    keepOriginals = snapshot.transfer.mode == TransferMode.COPY,
                    states = changes,
                    rootLabel = snapshot.rootLabel ?: "",
                    id = newToken(),
                    nowMillis = currentTimeMillis(),
                )
            }
            return
        }
        launchBatch(snapshot.batchKind, snapshot.hasSamples, total = snapshot.summary.changedCount, fallbackError = "Execution error") { journal, onProgress ->
            val result = TwoPhaseRenameExecutor.execute(
                items = snapshot.previewItems,
                ops = fileSystem.renameOperations,
                rootLabel = snapshot.rootLabel ?: "",
                token = newToken(),
                nowMillis = currentTimeMillis(),
                journal = journal,
                states = changes.takeIf { snapshot.settings.allowFileChanges },
                onProgress = onProgress,
            )
            val done = result.undoBatch
            if (done != null) {
                _state.update { it.withDone(done).copy(manualNames = emptyMap(), rulesApplied = true).afterNumbering(snapshot) }
            }
            recordResult(
                result = result,
                message = BatchStrings.done(snapshot.batchKind, result.succeeded, result.failed),
                offersUndo = done != null,
                quiet = !snapshot.settings.showResultMessage && result.failed == 0,
            )
        }
    }

    fun undoLastBatch() {
        val snapshot = _state.value
        val batch = snapshot.undoStack.firstOrNull() ?: return
        if (snapshot.isScanning || snapshot.unfinished != null) return
        if (batch.mappings.any { it.movedTo != null }) {
            startTransfer(null, batch.mappings.size, snapshot) { TransferJob.undoing(batch, newToken(), currentTimeMillis()) }
            return
        }
        launchBatch(null, batch.isOfSamples, total = batch.mappings.size, fallbackError = "Undo failed") { journal, onProgress ->
            val result = TwoPhaseRenameExecutor.undo(
                batch = batch,
                ops = fileSystem.renameOperations,
                token = newToken(),
                nowMillis = currentTimeMillis(),
                journal = journal,
                states = fileSystem.fileChanges,
                onProgress = onProgress,
            )
            _state.update { it.withUndone(batch, result.undoBatch) }
            recordResult(
                result = result,
                message = currentStrings().undoDone(result.succeeded, result.failed, result.skipped),
                offersUndo = false,
                quiet = !snapshot.settings.showResultMessage && result.failed == 0 && result.skipped == 0,
            )
        }
    }

    private val UndoBatch.isOfSamples get() = mappings.any { isSampleRef(it.oldRef) }

    /** Trying things out on the samples never pushes a rename of real files out of the history. */
    private fun List<UndoBatch>.limited(limit: Int): List<UndoBatch> {
        val kept = groupBy { it.isOfSamples }.values.flatMap { it.take(limit) }.toSet()
        return filter { it in kept }
    }

    private fun NameCraftUiState.withDone(batch: UndoBatch) = copy(
        undoStack = (listOf(batch) + undoStack.filterNot { it.id == batch.id }).limited(settings.undoLimit),
        selectionRefs = selectionRefs?.let { RefRemapper.forward(it, batch.mappings) },
        excluded = RefRemapper.forward(excluded.toList(), batch.mappings).toSet(),
        manualOrder = manualOrder?.let { RefRemapper.forward(it, batch.mappings) },
        viewedId = viewedId?.let { RefRemapper.forward(listOf(it), batch.mappings).firstOrNull() },
    )

    private fun NameCraftUiState.withUndone(batch: UndoBatch, remaining: UndoBatch?): NameCraftUiState {
        fun restored(refs: List<String>): List<String> {
            val original = RefRemapper.backward(refs, batch.mappings)
            return if (remaining == null) original else RefRemapper.forward(original, remaining.mappings)
        }
        return copy(
            undoStack = undoStack.mapNotNull { if (it.id == batch.id) remaining else it },
            selectionRefs = selectionRefs?.let(::restored),
            excluded = restored(excluded.toList()).toSet(),
            manualOrder = manualOrder?.let(::restored),
            viewedId = viewedId?.let { restored(listOf(it)).firstOrNull() },
            rulesApplied = false,
        )
    }

    /** The screen a transfer was started from; gone when the program was closed since. */
    private var transferStart: Pair<String, NameCraftUiState>? = null

    private fun startTransfer(kind: BatchKind?, total: Int, snapshot: NameCraftUiState, plan: suspend () -> TransferJob) {
        val ops = fileSystem.transfers ?: return
        launchWork(kind, total, canPause = true, fallbackError = "The transfer failed") {
            // Another window may have left one since this one was opened.
            findUnfinishedTransfer()
            if (_state.value.unfinished != null) return@launchWork showBanner(BatchStrings.UNFINISHED_FIRST, kind = BannerKind.INFO)
            val job = plan()
            val log = openLog(KEY_TRANSFER) ?: throw IllegalStateException(BatchStrings.NO_JOURNAL)
            runTransfer(job, null, ops, log) {
                ops.keepAccess(job.refs)
                it.begin(job)
                transferStart = job.id to snapshot
            }
        }
    }

    /** Stops after the block being copied. The rest waits for [continueTransfer], also after a restart. */
    fun pauseTransfer() {
        isPausedByUser = true
        interruptTransfer()
    }

    /** Like [pauseTransfer], but the rest goes on by itself: at the next start or with [continueInterrupted]. */
    fun interruptTransfer() = _state.update { if (it.isExecuting && it.canPause) it.copy(isPausing = true) else it }

    fun continueTransfer() = resumeTransfer(stops = false)

    /** Keeps what is done and leaves the rest where it is. */
    fun stopTransfer() = resumeTransfer(stops = true)

    /** Goes on with what anything but the user has interrupted. Returns whether a transfer is running now. */
    suspend fun continueInterrupted(): Boolean {
        isReady.await()
        // One that is just being interrupted still has to put everything down before it can go on.
        _state.first { !(it.isExecuting && it.isPausing) }
        if (!_state.value.isExecuting) withContext(Dispatchers.Default) {
            findUnfinishedTransfer()
            goOnByItself()
        }
        return _state.value.let { it.isExecuting && it.canPause }
    }

    private fun goOnByItself() {
        if (_state.value.unfinished?.goesOnByItself == true) resumeTransfer(stops = false, TransferRun.AUTOMATIC)
    }

    private fun resumeTransfer(stops: Boolean, run: TransferRun = TransferRun.USER) {
        val ops = fileSystem.transfers ?: return
        val unfinished = _state.value.unfinished ?: return
        val kind = when (unfinished.kind) {
            TransferKind.COPY -> BatchKind.COPY
            TransferKind.MOVE -> BatchKind.MOVE
            TransferKind.UNDO -> null
        }
        launchWork(kind, unfinished.total, canPause = !stops, fallbackError = "The transfer failed") {
            val record = recovery.withLock { storage.readLeftoverLog(KEY_TRANSFER) }?.let(TransferJournal::read) ?: return@launchWork findUnfinishedTransfer()
            try {
                ops.regainAccess(record.job.refs)
            } catch (e: Throwable) {
                if (!stops) throw e
            }
            val log = openLog(KEY_TRANSFER, keep = true) ?: throw IllegalStateException(BatchStrings.NO_JOURNAL)
            runTransfer(record.job, record, ops, log, stops) {
                it.goOn(run)
                // Whoever wants it to end does not want it to go on after a crash.
                if (stops) it.pause()
            }
        }
    }

    private suspend fun runTransfer(
        job: TransferJob,
        record: TransferRecord?,
        ops: TransferOperations,
        log: AppendLog,
        stops: Boolean = false,
        prepare: suspend (TransferJournal) -> Unit,
    ) {
        var isClosed = false
        try {
            val journal = TransferJournal(log)
            prepare(journal)
            val runner = TransferRunner(
                job = job,
                ops = ops,
                journal = journal,
                states = fileSystem.fileChanges,
                nowMillis = currentTimeMillis(),
                earlier = record,
                isPaused = { !stops && _state.value.isPausing },
                onProgress = { done, all, part -> _state.update { it.copy(executionDone = done, executionTotal = all, executionPart = part) } },
            )
            if (stops) runner.stop() else runner.run()
            val result = runner.result()
            if (runner.isComplete) {
                val isStored = concludeTransfer(job, result)
                recordResult(
                    result = result,
                    message = BatchStrings.transferred(job.kind, result.succeeded, result.failed, result.skipped, stops),
                    offersUndo = job.kind == TransferKind.MOVE && result.undoBatch != null,
                    quiet = !_state.value.settings.showResultMessage && result.failed == 0 && result.skipped == 0,
                )
                isClosed = true
                if (isStored) {
                    log.discard()
                    ops.releaseAccess(job.refs)
                } else log.close()
                _state.update { it.copy(unfinished = null) }
            } else {
                if (isPausedByUser) journal.pause()
                _state.update {
                    it.copy(
                        activityLog = (result.logs + it.activityLog).take(MAX_LOG_ENTRIES),
                        unfinished = UnfinishedTransfer(
                            job.kind, result.succeeded + result.failed + result.skipped, job.entries.size, job.destinationLabel, runner.interruption,
                        ),
                    )
                }
            }
        } finally {
            if (!isClosed) runCatching { log.close() }
        }
        if (!isClosed) findUnfinishedTransfer()
    }

    /** Hands a completed transfer over to the undo history. Returns whether that is stored. */
    private fun concludeTransfer(job: TransferJob, result: ExecutionResult): Boolean {
        val start = transferStart?.takeIf { it.first == job.id }?.second
        transferStart = null
        val done = result.undoBatch
        _state.update { state ->
            when {
                job.kind == TransferKind.UNDO && job.undo != null -> {
                    // A browser forgets the history with the page; what is left can still be undone.
                    val known = if (state.undoStack.any { it.id == job.undo.id }) state else state.copy(undoStack = listOf(job.undo) + state.undoStack)
                    known.withUndone(job.undo, done)
                }
                done != null -> state.withDone(done)
                else -> state
            }.let {
                if (job.kind == TransferKind.UNDO || start == null || result.succeeded == 0) it
                else it.copy(manualNames = emptyMap(), rulesApplied = true).afterNumbering(start)
            }
        }
        return persistUndoHistory()
    }

    /** Looks for a transfer that a closed or crashed program has left, and offers to go on with it. */
    private suspend fun findUnfinishedTransfer() = recovery.withLock {
        val transfers = fileSystem.transfers ?: return@withLock
        val lines = storage.readLeftoverLog(KEY_TRANSFER)
        if (lines == null) {
            _state.update { it.copy(unfinished = null) }
            return@withLock
        }
        val found = TransferJournal.read(lines)
        if (found != null && found.settled < found.job.entries.size) {
            val goesOn = found.mayGoOnByItself && try {
                transfers.hasAccess(found.job.refs)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
            _state.update {
                val reason = it.unfinished?.reason
                it.copy(
                    unfinished = UnfinishedTransfer(
                        found.job.kind, found.settled, found.job.entries.size, found.job.destinationLabel, reason, goesOn,
                    ),
                )
            }
            return@withLock
        }
        if (found != null) {
            // Only the undo history was still missing.
            val result = TransferRunner(found.job, transfers, TransferJournal(NoLog), null, currentTimeMillis(), found).result()
            if (!concludeTransfer(found.job, result)) return@withLock
        }
        storage.deleteLeftoverLog(KEY_TRANSFER)
        _state.update { it.copy(unfinished = null) }
    }

    /** Waits for whoever is just looking into the journal, which would seem like another window using it. */
    private suspend fun openLog(key: String, keep: Boolean = false) = recovery.withLock { storage.openLog(key, keep) }

    private object NoLog : AppendLog {
        override suspend fun append(line: String, durable: Boolean) = Unit
        override suspend fun close() = Unit
        override suspend fun discard() = Unit
    }

    private fun newToken() = "${currentTimeMillis()}_${ruleIdCounter++}"

    private fun NameCraftUiState.afterNumbering(before: NameCraftUiState): NameCraftUiState =
        if (settings.continueNumbering) withNumberingAfter(before.summary.numberedCount) else this

    /** Moves every active numbering on by [count] items, so the next batch carries on from there. */
    private fun NameCraftUiState.withNumberingAfter(count: Int): NameCraftUiState {
        fun next(start: Int, step: Int) =
            (start.toLong() + step.toLong() * count).coerceIn(-999_999_999L, 999_999_999L).toInt()
        return when (editorMode) {
            EditorMode.SIMPLE ->
                if (!simpleConfig.numberingEnabled || simpleConfig.numberPerFolder) this
                else copy(simpleConfig = simpleConfig.copy(numberStart = next(simpleConfig.numberStart, 1)))
            EditorMode.ADVANCED -> copy(
                advancedRules = advancedRules.map {
                    if (it is NumberingRule && it.enabled && it.scope == NumberScope.ALL) it.copy(start = next(it.start, it.step)) else it
                },
            )
        }
    }

    private fun recordResult(result: ExecutionResult, message: String, offersUndo: Boolean, quiet: Boolean) {
        _state.update { it.copy(activityLog = (result.logs + it.activityLog).take(MAX_LOG_ENTRIES)) }
        val isFine = result.failed == 0 && result.skipped == 0
        if (!quiet) showBanner(message, offersUndo, if (isFine) BannerKind.DONE else BannerKind.PROBLEM)
    }

    /**
     * Runs a journaled batch that cannot be cancelled halfway. The journal is only dropped once
     * the undo history that replaces it is stored.
     */
    private fun launchBatch(
        kind: BatchKind?,
        isOfSamples: Boolean,
        total: Int,
        fallbackError: String,
        run: suspend (RenameJournal, onProgress: (Int, Int) -> Unit) -> Unit,
    ) = launchWork(kind, total, canPause = false, fallbackError) {
        recoverInterruptedBatch()
        // Neither files in a browser nor samples can be found again later.
        val log = if (fileSystem.info.forgetsFiles || isOfSamples) null else openLog(KEY_JOURNAL)
        var isStored = false
        try {
            run(log?.let(::LogRenameJournal) ?: RenameJournal.None) { done, all ->
                _state.update { it.copy(executionDone = done, executionTotal = all) }
            }
            isStored = persistUndoHistory()
        } finally {
            runCatching { if (isStored) log?.discard() else log?.close() }
        }
    }

    /** Runs [work] to its end, whatever happens to the window, and then reads the folder again. */
    private fun launchWork(kind: BatchKind?, total: Int, canPause: Boolean, fallbackError: String, work: suspend () -> Unit) {
        // Claimed before launching, so a double click cannot start two batches.
        var claimed = false
        _state.update {
            claimed = !it.isExecuting
            if (it.isExecuting) it
            else it.copy(
                isExecuting = true, executionKind = kind, executionDone = 0, executionTotal = total, executionPart = 0f,
                canPause = canPause, isPausing = false, statusBanner = null,
            )
        }
        if (!claimed) return
        isPausedByUser = false

        scope.launch(NonCancellable + Dispatchers.Default) {
            try {
                work()
            } catch (e: Throwable) {
                val message = e.message ?: fallbackError
                val entry = ActivityLogEntry(
                    id = "${newToken()}_fatal",
                    timestampMillis = currentTimeMillis(),
                    level = LogLevel.ERROR,
                    sourceName = _state.value.rootLabel ?: "",
                    targetName = "",
                    message = message,
                )
                _state.update { it.copy(activityLog = listOf(entry) + it.activityLog) }
                showBanner(message)
                recoverInterruptedBatch()
                findUnfinishedTransfer()
            }

            try {
                val source = rescanCurrentSource()
                val taken = _state.value.transfer.destination?.let { fileSystem.transfers?.namesIn(it.ref) }
                _state.update {
                    it.copy(
                        isExecuting = false,
                        isPausing = false,
                        transfer = if (taken == null) it.transfer
                        else it.transfer.copy(destination = it.transfer.destination?.copy(takenNames = taken, takenBelow = emptyMap())),
                        allItems = source?.items?.arranged() ?: it.allItems,
                        occupiedNames = source?.occupiedNames ?: it.occupiedNames,
                    ).withOutdatedPreview()
                }
            } catch (e: Throwable) {
                _state.update { it.copy(isExecuting = false, isPausing = false).withOutdatedPreview() }
                showBanner(e.message ?: "Rescan failed", offersUndo = _state.value.bannerOffersUndo)
            }
            // Back to the UI scope, which owns the preview job.
            scope.launch {
                details.clear()
                hashes.clear()
                schedulePreview(immediate = true)
                // Not yet done when a transfer went on right at the start.
                openAtStartup()
            }
        }
    }

    /**
     * If an earlier run died halfway, offers what it had done so far as an undoable batch. Files
     * are left alone until the user decides, since their drive may not even be connected.
     */
    private suspend fun recoverInterruptedBatch() = recovery.withLock {
        if (fileSystem.info.forgetsFiles) return@withLock
        val lines = storage.readLeftoverLog(KEY_JOURNAL) ?: return@withLock
        val batch = JournalRecovery.recover(lines, fileSystem.renameOperations)
        if (batch != null) {
            _state.update { state ->
                state.copy(
                    undoStack = (listOf(batch) + state.undoStack.filterNot { it.id == batch.id })
                        .limited(state.settings.undoLimit),
                    statusBanner = currentStrings().interruptedBatch(batch.mappings.size),
                    bannerOffersUndo = true,
                    bannerKind = BannerKind.INFO,
                )
            }
            if (!persistUndoHistory()) return@withLock
        }
        storage.deleteLeftoverLog(KEY_JOURNAL)
    }

    /** Every rule change ends up in [schedulePreview]; typing should not write a file per key. */
    private fun scheduleSessionSave() {
        if (!_state.value.settings.restoreRules) return
        sessionJob?.cancel()
        sessionJob = scope.launch {
            delay(SESSION_DEBOUNCE_MS)
            persistSession()
        }
    }

    /** Details read so far, so that an interrupted preview does not start over. Used on the UI scope only. */
    private val details = HashMap<String, FileDetails?>()
    private val hashes = HashMap<String, Map<String, String>?>()

    /**
     * The items of [snap], with what is written inside the files when a rule, the order or a new
     * date needs it. Reading takes a while, so nothing else ever asks for it.
     */
    private suspend fun withDetails(snap: NameCraftUiState): List<FileItem> = withHashes(snap, withInsides(snap))

    private suspend fun withInsides(snap: NameCraftUiState): List<FileItem> {
        val needed = snap.settings.sortKey == SortKey.TAKEN ||
            snap.activeFileChanges.time == TimeSource.TAKEN ||
            RuleEngine.needsDetails(snap.templates)
        if (!needed) return snap.allItems
        val unread = snap.allItems.filter { !it.hasDetails && !it.isDirectory && DetailsReader.canRead(it.name) }
        if (unread.isEmpty()) return snap.allItems
        readInto(details, unread, DETAILS_AT_ONCE, { it.version }) { fileSystem.readDetails(it) }
        var items = snap.allItems.map { item ->
            if (item.hasDetails || item.version !in details) item
            else details[item.version]?.let(item::with) ?: item.copy(hasDetails = true)
        }
        if (snap.settings.sortKey == SortKey.TAKEN && snap.manualOrder == null) {
            items = items.sortedWith(NaturalOrder.fileItems(snap.settings))
        }
        _state.update { if (it.allItems === snap.allItems) it.copy(allItems = items) else it }
        return items
    }

    /** Checksums need the whole file, so only those that get one are read. */
    private suspend fun withHashes(snap: NameCraftUiState, items: List<FileItem>): List<FileItem> {
        val kinds = if (snap.rulesApplied) emptySet() else RuleEngine.neededHashes(snap.templates)
        if (kinds.isEmpty()) return items
        val wanted = FilterEngine.filter(items, snap.includeHidden, snap.activeTarget, snap.filterQuery)
            .filter { !it.isDirectory && it.id !in snap.excluded }
        val names = kinds.map { it.token }.sorted().joinToString()
        fun key(item: FileItem) = "$names|${item.version}"
        readInto(hashes, wanted, HASHES_AT_ONCE, ::key) { item ->
            val running = kinds.associateWith { it.start() }
            val isRead = fileSystem.readAll(item) { bytes, length -> running.values.forEach { it.add(bytes, length) } }
            if (isRead) running.entries.associate { (kind, hash) -> kind.token to hash.hex() } else null
        }
        return items.map { item -> hashes[key(item)]?.let { item.copy(hashes = it) } ?: item }
    }

    private val FileItem.version get() = "$id|$sizeBytes|$lastModifiedMillis"

    /** Fills [known] with what [read] finds in those of the [items] that are still missing there. */
    private suspend fun <T> readInto(
        known: MutableMap<String, T?>,
        items: List<FileItem>,
        atOnce: Int,
        key: (FileItem) -> String,
        read: suspend (FileItem) -> T?,
    ) {
        val missing = items.filter { key(it) !in known }
        try {
            missing.chunked(atOnce).forEachIndexed { index, part ->
                _state.update { it.copy(detailsDone = items.size - missing.size + index * atOnce, detailsTotal = items.size) }
                val found = coroutineScope {
                    part.map { item ->
                        async(Dispatchers.Default) {
                            try {
                                read(item)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Throwable) {
                                // Locked, gone or damaged: the preview then says what is missing.
                                null
                            }
                        }
                    }.awaitAll()
                }
                part.forEachIndexed { i, item -> known[key(item)] = found[i] }
            }
        } finally {
            _state.update { it.copy(detailsDone = 0, detailsTotal = 0) }
        }
    }

    private fun schedulePreview(immediate: Boolean = false) {
        previewJob?.cancel()
        _state.update { it.withOutdatedPreview() }
        scheduleSessionSave()
        previewJob = scope.launch {
            if (!immediate) {
                delay(PREVIEW_DEBOUNCE_MS)
            }
            val snap = _state.value
            val items = withDetails(snap)
            suspend fun compute(destination: Destination?) = withContext(Dispatchers.Default) {
                PreviewPipeline.compute(
                    allItems = items,
                    rules = if (snap.rulesApplied) emptyList() else snap.activeRules,
                    includeHidden = snap.includeHidden,
                    target = snap.activeTarget,
                    filterQuery = snap.filterQuery,
                    occupiedNames = snap.occupiedNames,
                    copySuffix = snap.settings.copySuffix.takeIf { snap.settings.takenNames == TakenNamePolicy.ADD_NUMBER },
                    excluded = snap.excluded,
                    manualNames = snap.manualNames,
                    destination = destination,
                    changes = snap.activeFileChanges,
                    keepsMatching = snap.settings.keepMatching,
                    checkCancelled = { ensureActive() },
                )
            }
            var destination = snap.activeTransfer
            var output = compute(destination)
            val unseen = if (destination == null) emptyList()
            else output.allItems.map { it.folder }.distinct().filter { it.isNotEmpty() && it.lowercase() !in destination.takenBelow }
            if (destination != null && unseen.isNotEmpty()) {
                val names = withContext(Dispatchers.Default) { TargetFolders.look(destination, unseen, fileSystem.transfers!!) }
                destination = destination.copy(takenBelow = destination.takenBelow + names)
                output = compute(destination)
            }
            _state.update {
                if (it.previewRequest != snap.previewRequest) it
                else it.copy(
                    transfer = if (destination == null) it.transfer
                    else it.transfer.copy(destination = it.transfer.destination?.copy(takenBelow = destination.takenBelow)),
                    previewItems = output.allItems,
                    summary = output.summary,
                    isPreviewStale = false,
                    issuesOnly = it.issuesOnly && (output.summary.blockingCount > 0 || output.summary.warningCount > 0),
                )
            }
        }
    }

    companion object {
        private const val KEY_SETTINGS = "settings"
        private const val KEY_SESSION = "session"
        private const val KEY_PRESETS = "presets"
        private const val KEY_PRESETS_BACKUP = "presets_unreadable"
        private const val KEY_UNDO = "undo_history"
        private const val KEY_JOURNAL = "rename_journal"
        private const val KEY_TRANSFER = "transfer_journal"
        private const val MAX_LOG_ENTRIES = 5_000
        private const val DETAILS_AT_ONCE = 16
        private const val HASHES_AT_ONCE = 4
        private const val PREVIEW_DEBOUNCE_MS = 45L
        private const val SESSION_DEBOUNCE_MS = 400L
    }
}

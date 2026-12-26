package com.namecraft.state

import com.namecraft.engine.DateFormatter
import com.namecraft.engine.JournalRecovery
import com.namecraft.engine.LogRenameJournal
import com.namecraft.engine.NaturalOrder
import com.namecraft.engine.PreviewPipeline
import com.namecraft.engine.RefRemapper
import com.namecraft.engine.RenameJournal
import com.namecraft.engine.TwoPhaseRenameExecutor
import com.namecraft.i18n.EnglishStrings
import com.namecraft.model.ActivityLogEntry
import com.namecraft.model.AppSettings
import com.namecraft.model.CaseRule
import com.namecraft.model.EditorMode
import com.namecraft.model.ExecutionResult
import com.namecraft.model.ExtensionRule
import com.namecraft.model.FileItem
import com.namecraft.model.InsertRule
import com.namecraft.model.LogLevel
import com.namecraft.model.NumberingRule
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
import com.namecraft.model.TrimCleanRule
import com.namecraft.model.UiDensity
import com.namecraft.model.UndoBatch
import com.namecraft.model.withCollapsed
import com.namecraft.model.withEnabled
import com.namecraft.model.withId
import com.namecraft.platform.AppendLog
import com.namecraft.platform.PickedSource
import com.namecraft.platform.PlatformFileSystem
import com.namecraft.platform.PlatformInfo
import com.namecraft.platform.PlatformKind
import com.namecraft.platform.PlatformStorage
import com.namecraft.platform.SAMPLE_ROOT
import com.namecraft.platform.currentTimeMillis
import kotlin.concurrent.Volatile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
}

/** What slides in from the right, one at a time. */
enum class SidePanel { APPEARANCE, SETTINGS, ACTIVITY }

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
    val isExecuting: Boolean = false,
    val executionDone: Int = 0,
    val executionTotal: Int = 0,
    val undoStack: List<UndoBatch> = emptyList(),
    val activityLog: List<ActivityLogEntry> = emptyList(),
    val sidePanel: SidePanel? = null,
    /** True while the user is asked whether to go ahead with the rename. */
    val isConfirmingRename: Boolean = false,
    val statusBanner: String? = null,
    val bannerOffersUndo: Boolean = false,
    val presetError: String? = null,
) {
    val includeSubfolders: Boolean get() = settings.includeSubfolders
    val includeHidden: Boolean get() = settings.includeHidden
    val changedOnly: Boolean get() = settings.changedOnly

    /** What is really renamed; [target] keeps the choice for the next folder. */
    val activeTarget: RenameTarget get() = if (canRenameFolders) target else RenameTarget.FILES_ONLY

    val activeRules: List<RenameRule>
        get() = when (editorMode) {
            EditorMode.SIMPLE -> simpleConfig.toRules()
            EditorMode.ADVANCED -> advancedRules
        }

    val visiblePreviewItems: List<PreviewItem> by lazy {
        when {
            issuesOnly && (summary.blockingCount > 0 || summary.warningCount > 0) ->
                previewItems.filter { it.issues.isNotEmpty() }
            changedOnly && !rulesApplied -> previewItems.filter { it.isChanged || it.hasBlockingIssue }
            settings.groupChanged && !rulesApplied ->
                previewItems.partition { it.isChanged || it.hasBlockingIssue }.let { (changed, rest) -> changed + rest }
            else -> previewItems
        }
    }

    fun withOutdatedPreview() = copy(isPreviewStale = true, previewRequest = previewRequest + 1)

    val canExecute: Boolean
        get() = !isScanning &&
            !isExecuting &&
            !rulesApplied &&
            summary.changedCount > 0 &&
            summary.blockingCount == 0
}

class NameCraftController(
    private val scope: CoroutineScope,
    val fileSystem: PlatformFileSystem,
    private val storage: PlatformStorage,
) {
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
    private var subfoldersBeforeRescan: Boolean? = null
    private var previewJob: Job? = null
    private var sessionJob: Job? = null
    private var ruleIdCounter = 1L

    /** A batch started right after launch waits for the recovery, which still holds the journal. */
    private val recovery = Mutex()

    init {
        loadPersistedState()
        if (fileSystem.info.isDemoSandbox) {
            loadDemoWorkspace()
        } else {
            scope.launch {
                withContext(Dispatchers.Default) { recoverInterruptedBatch() }
                reopenLastFolder()
            }
        }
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

        // The sandbox starts over on every visit, so an older history would point at nothing.
        if (fileSystem.info.isDemoSandbox) return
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
                it.copy(allItems = it.allItems.sortedWith(NaturalOrder.fileItems(after))).withOutdatedPreview()
            }
        }
        val namesAffected = after.takenNames != before.takenNames || after.copySuffix != before.copySuffix ||
            after.includeHidden != before.includeHidden
        if (reordered || namesAffected) schedulePreview(immediate = true)
    }

    private fun sortFields(s: AppSettings) = listOf(s.sortKey, s.sortDescending, s.naturalSort, s.foldersFirst)

    fun resetSettings() = updateSettings { it.withDefaultBehavior(defaultSettings) }

    fun resetAppearance() = updateSettings { it.withLookOf(defaultSettings) }

    fun openPanel(panel: SidePanel?) = _state.update { it.copy(sidePanel = panel) }

    /** For buttons and shortcuts that open a panel and close it again. */
    fun togglePanel(panel: SidePanel) = _state.update { it.copy(sidePanel = panel.takeIf { _ -> it.sidePanel != panel }) }

    /** Moves the interface size by [steps]; 0 returns to 100 %. */
    fun zoom(steps: Int) = updateSettings { current ->
        val sizes = AppSettings.ZOOM_STEPS
        val nearest = sizes.indices.minBy { kotlin.math.abs(sizes[it] - current.zoomPercent) }
        current.copy(zoomPercent = if (steps == 0) 100 else sizes[(nearest + steps).coerceIn(sizes.indices)])
    }

    /** Sorts by [key], or flips the direction when it already is the sort column. */
    fun sortBy(key: SortKey) = updateSettings {
        if (it.sortKey == key) it.copy(sortDescending = !it.sortDescending) else it.copy(sortKey = key, sortDescending = false)
    }

    private fun readSession(): SavedSession? =
        storage.readText(KEY_SESSION)?.let { runCatching { json.decodeFromString<SavedSession>(it) }.getOrNull() }

    /** Stores only what the user asked to have back at the next start. */
    private fun persistSession() {
        val s = _state.value
        if (fileSystem.info.isDemoSandbox && !s.settings.restoreRules) return
        if (!s.settings.restoreRules && !s.settings.reopenLastFolder) return
        // Individually picked items are not a folder that could be opened again.
        val folder = if (s.settings.reopenLastFolder && s.selectionRefs == null) s.rootRef else null
        val rules = s.settings.restoreRules
        val session = SavedSession(
            rootRef = folder,
            rootLabel = if (folder != null) s.rootLabel else null,
            editorMode = if (rules) s.editorMode else EditorMode.SIMPLE,
            simpleConfig = if (rules) s.simpleConfig else SimpleConfig(),
            advancedRules = if (rules) s.advancedRules else emptyList(),
        )
        storage.writeText(KEY_SESSION, json.encodeToString(session))
    }

    private fun reopenLastFolder() {
        val snapshot = _state.value
        if (!snapshot.settings.reopenLastFolder || snapshot.rootRef != null || snapshot.isScanning) return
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
        fileSystem.info.isDemoSandbox ||
            storage.writeText(KEY_UNDO, compactJson.encodeToString(_state.value.undoStack))

    private fun showBanner(message: String, offersUndo: Boolean = false) {
        _state.update { it.copy(statusBanner = message, bannerOffersUndo = offersUndo) }
    }

    private fun currentStrings() = EnglishStrings

    private fun loadDemoWorkspace() {
        launchScan("Failed to load the sample") {
            val picked = fileSystem.resetDemo() ?: return@launchScan null
            picked.copy(items = fileSystem.scanRoot(picked.rootRef, _state.value.includeSubfolders) {})
        }
    }

    fun resetDemo() {
        if (!fileSystem.info.isDemoSandbox || _state.value.isExecuting) return
        // The samples start over; what was renamed elsewhere can still be undone.
        _state.update { state ->
            state.copy(undoStack = state.undoStack.filterNot { batch -> batch.mappings.any { it.oldRef.startsWith("$SAMPLE_ROOT/") } })
        }
        loadDemoWorkspace()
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

    private fun List<FileItem>.arranged(): List<FileItem> =
        distinctBy { it.id }.sortedWith(NaturalOrder.fileItems(_state.value.settings))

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
        showBanner(currentStrings().copiedToClipboard)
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
            showBanner(currentStrings().previewUpdating)
            return
        }
        launchBatch(total = snapshot.summary.changedCount, fallbackError = "Execution error") { journal, onProgress ->
            val result = TwoPhaseRenameExecutor.execute(
                items = snapshot.previewItems,
                ops = fileSystem.renameOperations,
                rootLabel = snapshot.rootLabel ?: "",
                token = newToken(),
                nowMillis = currentTimeMillis(),
                journal = journal,
                onProgress = onProgress,
            )
            val done = result.undoBatch
            if (done != null) {
                _state.update { state ->
                    state.copy(
                        undoStack = (listOf(done) + state.undoStack).take(state.settings.undoLimit),
                        selectionRefs = state.selectionRefs?.let { RefRemapper.forward(it, done.mappings) },
                        rulesApplied = true,
                    ).let { if (it.settings.continueNumbering) it.withNumberingAfter(snapshot.previewItems.size) else it }
                }
            }
            recordResult(
                result = result,
                message = currentStrings().executionDone(result.succeeded, result.failed, result.skipped),
                offersUndo = done != null,
                quiet = !snapshot.settings.showResultMessage && result.failed == 0,
            )
        }
    }

    fun undoLastBatch() {
        val snapshot = _state.value
        val batch = snapshot.undoStack.firstOrNull() ?: return
        if (snapshot.isScanning) return
        launchBatch(total = batch.mappings.size, fallbackError = "Undo failed") { journal, onProgress ->
            val result = TwoPhaseRenameExecutor.undo(
                batch = batch,
                ops = fileSystem.renameOperations,
                token = newToken(),
                nowMillis = currentTimeMillis(),
                journal = journal,
                onProgress = onProgress,
            )
            val remaining = result.undoBatch
            _state.update { state ->
                state.copy(
                    undoStack = state.undoStack.mapNotNull { if (it.id == batch.id) remaining else it },
                    selectionRefs = state.selectionRefs?.let { refs ->
                        val original = RefRemapper.backward(refs, batch.mappings)
                        if (remaining == null) original else RefRemapper.forward(original, remaining.mappings)
                    },
                    rulesApplied = false,
                )
            }
            recordResult(
                result = result,
                message = currentStrings().undoDone(result.succeeded, result.failed, result.skipped),
                offersUndo = false,
                quiet = !snapshot.settings.showResultMessage && result.failed == 0 && result.skipped == 0,
            )
        }
    }

    private fun newToken() = "${currentTimeMillis()}_${ruleIdCounter++}"

    /** Moves every active numbering on by [count] items, so the next batch carries on from there. */
    private fun NameCraftUiState.withNumberingAfter(count: Int): NameCraftUiState {
        fun next(start: Int, step: Int) =
            (start.toLong() + step.toLong() * count).coerceIn(-999_999_999L, 999_999_999L).toInt()
        return when (editorMode) {
            EditorMode.SIMPLE ->
                if (!simpleConfig.numberingEnabled) this
                else copy(simpleConfig = simpleConfig.copy(numberStart = next(simpleConfig.numberStart, 1)))
            EditorMode.ADVANCED -> copy(
                advancedRules = advancedRules.map {
                    if (it is NumberingRule && it.enabled) it.copy(start = next(it.start, it.step)) else it
                },
            )
        }
    }

    private fun recordResult(result: ExecutionResult, message: String, offersUndo: Boolean, quiet: Boolean) {
        _state.update { it.copy(activityLog = (result.logs + it.activityLog).take(MAX_LOG_ENTRIES)) }
        if (!quiet) showBanner(message, offersUndo)
    }

    /**
     * Runs a journaled batch that cannot be cancelled halfway. The journal is only dropped once
     * the undo history that replaces it is stored.
     */
    private fun launchBatch(
        total: Int,
        fallbackError: String,
        run: suspend (RenameJournal, onProgress: (Int, Int) -> Unit) -> Unit,
    ) {
        // Claimed before launching, so a double click cannot start two batches.
        var claimed = false
        _state.update {
            claimed = !it.isExecuting
            if (it.isExecuting) it
            else it.copy(isExecuting = true, executionDone = 0, executionTotal = total, statusBanner = null)
        }
        if (!claimed) return

        scope.launch(NonCancellable + Dispatchers.Default) {
            var log: AppendLog? = null
            try {
                recoverInterruptedBatch()
                log = storage.openLog(KEY_JOURNAL)
                run(log?.let(::LogRenameJournal) ?: RenameJournal.None) { done, all ->
                    _state.update { it.copy(executionDone = done, executionTotal = all) }
                }
                if (persistUndoHistory()) log?.discard() else log?.close()
                log = null
            } catch (e: Throwable) {
                runCatching { log?.close() }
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
            }

            try {
                val source = rescanCurrentSource()
                _state.update {
                    it.copy(
                        isExecuting = false,
                        allItems = source?.items?.arranged() ?: it.allItems,
                        occupiedNames = source?.occupiedNames ?: it.occupiedNames,
                    ).withOutdatedPreview()
                }
            } catch (e: Throwable) {
                _state.update { it.copy(isExecuting = false).withOutdatedPreview() }
                showBanner(e.message ?: "Rescan failed", offersUndo = _state.value.bannerOffersUndo)
            }
            // Back to the UI scope, which owns the preview job.
            scope.launch { schedulePreview(immediate = true) }
        }
    }

    /**
     * If an earlier run died halfway, offers what it had done so far as an undoable batch. Files
     * are left alone until the user decides, since their drive may not even be connected.
     */
    private suspend fun recoverInterruptedBatch() = recovery.withLock {
        val lines = storage.readLeftoverLog(KEY_JOURNAL) ?: return@withLock
        val batch = JournalRecovery.recover(lines, fileSystem.renameOperations)
        if (batch != null) {
            _state.update { state ->
                state.copy(
                    undoStack = (listOf(batch) + state.undoStack.filterNot { it.id == batch.id })
                        .take(state.settings.undoLimit),
                    statusBanner = currentStrings().interruptedBatch(batch.mappings.size),
                    bannerOffersUndo = true,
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

    private fun schedulePreview(immediate: Boolean = false) {
        previewJob?.cancel()
        _state.update { it.withOutdatedPreview() }
        scheduleSessionSave()
        previewJob = scope.launch {
            if (!immediate) {
                delay(PREVIEW_DEBOUNCE_MS)
            }
            val snap = _state.value
            val output = withContext(Dispatchers.Default) {
                PreviewPipeline.compute(
                    allItems = snap.allItems,
                    rules = if (snap.rulesApplied) emptyList() else snap.activeRules,
                    includeHidden = snap.includeHidden,
                    target = snap.activeTarget,
                    filterQuery = snap.filterQuery,
                    occupiedNames = snap.occupiedNames,
                    copySuffix = snap.settings.copySuffix.takeIf { snap.settings.takenNames == TakenNamePolicy.ADD_NUMBER },
                    checkCancelled = { ensureActive() },
                )
            }
            _state.update {
                if (it.previewRequest != snap.previewRequest) it
                else it.copy(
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
        private const val MAX_LOG_ENTRIES = 5_000
        private const val PREVIEW_DEBOUNCE_MS = 45L
        private const val SESSION_DEBOUNCE_MS = 400L
    }
}

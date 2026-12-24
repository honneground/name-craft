package com.namecraft.state

import com.namecraft.engine.DateFormatter
import com.namecraft.engine.PreviewPipeline
import com.namecraft.engine.TwoPhaseRenameExecutor
import com.namecraft.i18n.resolveStrings
import com.namecraft.model.ActivityLogEntry
import com.namecraft.model.AppLanguage
import com.namecraft.model.AppSettings
import com.namecraft.model.CaseRule
import com.namecraft.model.EditorMode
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
import com.namecraft.model.SimpleConfig
import com.namecraft.model.ThemeMode
import com.namecraft.model.TrimCleanRule
import com.namecraft.model.UndoBatch
import com.namecraft.model.withCollapsed
import com.namecraft.model.withEnabled
import com.namecraft.platform.PlatformFileSystem
import com.namecraft.platform.PlatformInfo
import com.namecraft.platform.PlatformStorage
import com.namecraft.platform.currentTimeMillis
import com.namecraft.platform.isSystemLanguageChinese
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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

data class NameCraftUiState(
    val platformInfo: PlatformInfo,
    val rootRef: String? = null,
    val rootLabel: String? = null,
    val allItems: List<FileItem> = emptyList(),
    val includeSubfolders: Boolean = false,
    val includeHidden: Boolean = false,
    val changedOnly: Boolean = false,
    val filterQuery: String = "",
    val target: RenameTarget = RenameTarget.FILES_ONLY,
    val editorMode: EditorMode = EditorMode.SIMPLE,
    val simpleConfig: SimpleConfig = SimpleConfig(),
    val advancedRules: List<RenameRule> = emptyList(),
    val presets: List<RulePreset> = emptyList(),
    val activePresetId: String? = null,
    val previewItems: List<PreviewItem> = emptyList(),
    val summary: PreviewSummary = PreviewSummary(),
    val isScanning: Boolean = false,
    val scannedCount: Int = 0,
    val isExecuting: Boolean = false,
    val executionDone: Int = 0,
    val executionTotal: Int = 0,
    val undoStack: List<UndoBatch> = emptyList(),
    val activityLog: List<ActivityLogEntry> = emptyList(),
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val statusBanner: String? = null,
    val presetError: String? = null,
) {
    val activeRules: List<RenameRule>
        get() = when (editorMode) {
            EditorMode.SIMPLE -> simpleConfig.toRules()
            EditorMode.ADVANCED -> advancedRules
        }

    val visiblePreviewItems: List<PreviewItem>
        get() = if (changedOnly) previewItems.filter { it.isChanged || it.hasBlockingIssue } else previewItems

    val canExecute: Boolean
        get() = !isScanning &&
            !isExecuting &&
            summary.changedCount > 0 &&
            summary.blockingCount == 0
}

class NameCraftController(
    private val scope: CoroutineScope,
    val fileSystem: PlatformFileSystem,
    private val storage: PlatformStorage,
    val systemIsChinese: Boolean = isSystemLanguageChinese(),
) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _state = MutableStateFlow(
        NameCraftUiState(platformInfo = fileSystem.info)
    )
    val state: StateFlow<NameCraftUiState> = _state.asStateFlow()

    private var scanJob: Job? = null
    private var previewJob: Job? = null
    private var ruleIdCounter = 1L

    init {
        loadPersistedState()
        if (fileSystem.info.isDemoSandbox) {
            loadDemoWorkspace()
        }
    }

    private fun loadPersistedState() {
        storage.readText(KEY_SETTINGS)?.let { raw ->
            runCatching { json.decodeFromString<AppSettings>(raw) }.getOrNull()?.let { saved ->
                val theme = runCatching { ThemeMode.valueOf(saved.themeMode) }.getOrDefault(ThemeMode.SYSTEM)
                val lang = runCatching { AppLanguage.valueOf(saved.language) }.getOrDefault(AppLanguage.SYSTEM)
                _state.update {
                    it.copy(
                        themeMode = theme,
                        language = lang,
                        includeSubfolders = saved.includeSubfolders,
                        includeHidden = saved.includeHidden,
                        changedOnly = saved.changedOnly,
                    )
                }
            }
        }

        storage.readText(KEY_PRESETS)?.let { raw ->
            runCatching { json.decodeFromString<PresetBundle>(raw) }.getOrNull()?.let { bundle ->
                _state.update { it.copy(presets = bundle.presets) }
            }
        }

        storage.readText(KEY_UNDO)?.let { raw ->
            runCatching { json.decodeFromString<List<UndoBatch>>(raw) }.getOrNull()?.let { history ->
                _state.update { it.copy(undoStack = history.take(MAX_UNDO_BATCHES)) }
            }
        }
    }

    private fun persistSettings() {
        val s = _state.value
        val payload = AppSettings(
            themeMode = s.themeMode.name,
            language = s.language.name,
            includeSubfolders = s.includeSubfolders,
            includeHidden = s.includeHidden,
            changedOnly = s.changedOnly,
        )
        storage.writeText(KEY_SETTINGS, json.encodeToString(payload))
    }

    private fun persistPresets() {
        val bundle = PresetBundle(version = 1, presets = _state.value.presets)
        storage.writeText(KEY_PRESETS, json.encodeToString(bundle))
    }

    private fun persistUndoHistory() {
        storage.writeText(KEY_UNDO, json.encodeToString(_state.value.undoStack))
    }

    private fun currentStrings() = resolveStrings(_state.value.language, systemIsChinese)

    private fun loadDemoWorkspace() {
        scanJob?.cancel()
        scanJob = scope.launch {
            val includeSub = _state.value.includeSubfolders
            val picked = fileSystem.resetDemo() ?: return@launch
            val items = fileSystem.scanRoot(picked.rootRef, includeSub) {}
            _state.update {
                it.copy(
                    rootRef = picked.rootRef,
                    rootLabel = picked.label,
                    allItems = items,
                    isScanning = false,
                    scannedCount = items.size,
                )
            }
            schedulePreview(immediate = true)
        }
    }

    fun resetDemo() {
        if (!fileSystem.info.isDemoSandbox) return
        _state.update { it.copy(undoStack = emptyList(), statusBanner = null) }
        loadDemoWorkspace()
    }

    fun openFolder() {
        scanJob?.cancel()
        scanJob = scope.launch {
            _state.update { it.copy(isScanning = true, scannedCount = 0, statusBanner = null) }
            try {
                val picked = fileSystem.pickDirectory(_state.value.includeSubfolders) { count ->
                    _state.update { it.copy(scannedCount = count) }
                }
                if (picked != null) {
                    _state.update {
                        it.copy(
                            rootRef = picked.rootRef,
                            rootLabel = picked.label,
                            allItems = picked.items,
                            isScanning = false,
                            scannedCount = picked.items.size,
                        )
                    }
                    schedulePreview(immediate = true)
                } else {
                    _state.update { it.copy(isScanning = false) }
                }
            } catch (_: CancellationException) {
                _state.update { it.copy(isScanning = false) }
            } catch (e: Throwable) {
                _state.update {
                    it.copy(
                        isScanning = false,
                        statusBanner = e.message ?: "Failed to scan folder",
                    )
                }
            }
        }
    }

    fun addFiles() {
        scanJob?.cancel()
        scanJob = scope.launch {
            _state.update { it.copy(isScanning = true, scannedCount = 0, statusBanner = null) }
            try {
                val picked = fileSystem.pickFiles(_state.value.includeSubfolders) { count ->
                    _state.update { it.copy(scannedCount = count) }
                }
                if (picked != null) {
                    _state.update {
                        it.copy(
                            rootRef = picked.rootRef,
                            rootLabel = picked.label,
                            allItems = picked.items,
                            isScanning = false,
                            scannedCount = picked.items.size,
                        )
                    }
                    schedulePreview(immediate = true)
                } else {
                    _state.update { it.copy(isScanning = false) }
                }
            } catch (_: CancellationException) {
                _state.update { it.copy(isScanning = false) }
            } catch (e: Throwable) {
                _state.update {
                    it.copy(
                        isScanning = false,
                        statusBanner = e.message ?: "Failed to read files",
                    )
                }
            }
        }
    }

    fun applyLoadedSource(rootRef: String, label: String, items: List<FileItem>) {
        _state.update {
            it.copy(
                rootRef = rootRef,
                rootLabel = label,
                allItems = items,
                isScanning = false,
                scannedCount = items.size,
                statusBanner = null,
            )
        }
        schedulePreview(immediate = true)
    }

    fun cancelScan() {
        scanJob?.cancel()
        _state.update { it.copy(isScanning = false) }
    }

    fun setIncludeSubfolders(enabled: Boolean) {
        _state.update { it.copy(includeSubfolders = enabled) }
        persistSettings()
        val rootRef = _state.value.rootRef ?: return
        rescanRoot(rootRef)
    }

    private fun rescanRoot(rootRef: String) {
        scanJob?.cancel()
        scanJob = scope.launch {
            _state.update { it.copy(isScanning = true, scannedCount = 0) }
            try {
                val items = fileSystem.scanRoot(rootRef, _state.value.includeSubfolders) { count ->
                    _state.update { it.copy(scannedCount = count) }
                }
                _state.update {
                    it.copy(
                        allItems = items,
                        isScanning = false,
                        scannedCount = items.size,
                    )
                }
                schedulePreview(immediate = true)
            } catch (_: CancellationException) {
                _state.update { it.copy(isScanning = false) }
            } catch (e: Throwable) {
                _state.update {
                    it.copy(
                        isScanning = false,
                        statusBanner = e.message ?: "Rescan failed",
                    )
                }
            }
        }
    }

    fun setIncludeHidden(enabled: Boolean) {
        _state.update { it.copy(includeHidden = enabled) }
        persistSettings()
        schedulePreview(immediate = true)
    }

    fun setChangedOnly(enabled: Boolean) {
        _state.update { it.copy(changedOnly = enabled) }
        persistSettings()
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
        _state.update { it.copy(editorMode = mode) }
        schedulePreview(immediate = true)
    }

    fun updateSimpleConfig(transform: (SimpleConfig) -> SimpleConfig) {
        _state.update { it.copy(simpleConfig = transform(it.simpleConfig)) }
        schedulePreview()
    }

    fun clearCurrentRules() {
        _state.update {
            when (it.editorMode) {
                EditorMode.SIMPLE -> it.copy(simpleConfig = SimpleConfig())
                EditorMode.ADVANCED -> it.copy(advancedRules = emptyList(), activePresetId = null)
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
        _state.update { it.copy(advancedRules = it.advancedRules + newRule) }
        schedulePreview(immediate = true)
    }

    fun updateRule(updated: RenameRule) {
        _state.update { state ->
            state.copy(
                advancedRules = state.advancedRules.map { if (it.id == updated.id) updated else it }
            )
        }
        schedulePreview()
    }

    fun toggleRuleEnabled(id: String) {
        _state.update { state ->
            state.copy(
                advancedRules = state.advancedRules.map {
                    if (it.id == id) it.withEnabled(!it.enabled) else it
                }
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
            state.copy(advancedRules = list)
        }
        schedulePreview(immediate = true)
    }

    fun removeRule(id: String) {
        _state.update { state ->
            state.copy(advancedRules = state.advancedRules.filterNot { it.id == id })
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
                p.copy(id = "preset_${currentTimeMillis()}_${ruleIdCounter++}")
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

    fun setThemeMode(mode: ThemeMode) {
        _state.update { it.copy(themeMode = mode) }
        persistSettings()
    }

    fun setLanguage(language: AppLanguage) {
        _state.update { it.copy(language = language) }
        persistSettings()
    }

    fun dismissBanner() {
        _state.update { it.copy(statusBanner = null) }
    }

    fun copyText(text: String) {
        storage.copyToClipboard(text)
        _state.update { it.copy(statusBanner = currentStrings().copiedToClipboard) }
    }

    fun formatActivityLogText(): String {
        val entries = _state.value.activityLog
        return entries.joinToString("\n") { e ->
            val date = DateFormatter.formatIsoDate(e.timestampMillis)
            val time = DateFormatter.formatTimeOfDay(e.timestampMillis)
            "[$date $time] [${e.level}] ${e.sourceName} -> ${e.targetName}: ${e.message}"
        }
    }

    fun clearActivityLog() {
        _state.update { it.copy(activityLog = emptyList()) }
    }

    fun executeRename() {
        val snapshot = _state.value
        if (!snapshot.canExecute) return

        scope.launch {
            val token = currentTimeMillis().toString()
            _state.update {
                it.copy(
                    isExecuting = true,
                    executionDone = 0,
                    executionTotal = snapshot.summary.changedCount,
                    statusBanner = null,
                )
            }
            try {
                val result = TwoPhaseRenameExecutor.execute(
                    items = snapshot.previewItems,
                    ops = fileSystem.renameOperations,
                    rootLabel = snapshot.rootLabel ?: "",
                    token = token,
                    nowMillis = currentTimeMillis(),
                    onProgress = { done, total ->
                        _state.update { it.copy(executionDone = done, executionTotal = total) }
                    },
                )

                val newUndoStack = if (result.undoBatch != null) {
                    (listOf(result.undoBatch) + _state.value.undoStack).take(MAX_UNDO_BATCHES)
                } else {
                    _state.value.undoStack
                }

                val rootRef = snapshot.rootRef
                val refreshedItems = if (rootRef != null && !fileSystem.info.isDemoSandbox) {
                    fileSystem.scanRoot(rootRef, _state.value.includeSubfolders) {}
                } else if (rootRef != null) {
                    fileSystem.scanRoot(rootRef, _state.value.includeSubfolders) {}
                } else {
                    snapshot.allItems
                }

                _state.update {
                    it.copy(
                        isExecuting = false,
                        allItems = refreshedItems,
                        undoStack = newUndoStack,
                        activityLog = result.logs + it.activityLog,
                        statusBanner = currentStrings().executionDone(result.succeeded, result.failed, result.skipped),
                    )
                }
                persistUndoHistory()
                schedulePreview(immediate = true)
            } catch (e: Throwable) {
                val errEntry = ActivityLogEntry(
                    id = "${currentTimeMillis()}_fatal",
                    timestampMillis = currentTimeMillis(),
                    level = LogLevel.ERROR,
                    sourceName = snapshot.rootLabel ?: "",
                    targetName = "",
                    message = e.message ?: "Execution error",
                )
                _state.update {
                    it.copy(
                        isExecuting = false,
                        activityLog = listOf(errEntry) + it.activityLog,
                        statusBanner = e.message ?: "Execution error",
                    )
                }
            }
        }
    }

    fun undoLastBatch() {
        val batch = _state.value.undoStack.firstOrNull() ?: return
        if (_state.value.isExecuting) return

        scope.launch {
            val token = currentTimeMillis().toString()
            _state.update {
                it.copy(
                    isExecuting = true,
                    executionDone = 0,
                    executionTotal = batch.mappings.size,
                    statusBanner = null,
                )
            }
            try {
                val result = TwoPhaseRenameExecutor.undo(
                    batch = batch,
                    ops = fileSystem.renameOperations,
                    token = token,
                    nowMillis = currentTimeMillis(),
                    onProgress = { done, total ->
                        _state.update { it.copy(executionDone = done, executionTotal = total) }
                    },
                )
                val remainingUndo = _state.value.undoStack.drop(1)
                val rootRef = _state.value.rootRef
                val refreshedItems = if (rootRef != null) {
                    fileSystem.scanRoot(rootRef, _state.value.includeSubfolders) {}
                } else {
                    _state.value.allItems
                }
                _state.update {
                    it.copy(
                        isExecuting = false,
                        allItems = refreshedItems,
                        undoStack = remainingUndo,
                        activityLog = result.logs + it.activityLog,
                        statusBanner = currentStrings().undoDone(result.succeeded, result.failed, result.skipped),
                    )
                }
                persistUndoHistory()
                schedulePreview(immediate = true)
            } catch (e: Throwable) {
                _state.update {
                    it.copy(
                        isExecuting = false,
                        statusBanner = e.message ?: "Undo failed",
                    )
                }
            }
        }
    }

    private fun schedulePreview(immediate: Boolean = false) {
        previewJob?.cancel()
        previewJob = scope.launch {
            if (!immediate) {
                delay(PREVIEW_DEBOUNCE_MS)
            }
            val snap = _state.value
            val output = withContext(Dispatchers.Default) {
                PreviewPipeline.compute(
                    allItems = snap.allItems,
                    rules = snap.activeRules,
                    includeHidden = snap.includeHidden,
                    target = snap.target,
                    filterQuery = snap.filterQuery,
                )
            }
            _state.update {
                it.copy(
                    previewItems = output.allItems,
                    summary = output.summary,
                )
            }
        }
    }

    companion object {
        private const val KEY_SETTINGS = "settings"
        private const val KEY_PRESETS = "presets"
        private const val KEY_UNDO = "undo_history"
        private const val MAX_UNDO_BATCHES = 20
        private const val PREVIEW_DEBOUNCE_MS = 45L
    }
}

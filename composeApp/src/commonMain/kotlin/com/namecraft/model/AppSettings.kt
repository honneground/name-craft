package com.namecraft.model

import kotlinx.serialization.Serializable

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** How dark the dark theme is; [BLACK] turns pixels off on OLED screens. */
enum class DarkStyle { DIM, DARK, BLACK }

/** How much of the accent color shows in backgrounds. */
enum class SurfaceTint { NEUTRAL, SUBTLE, STRONG }

enum class CornerStyle { SQUARE, ROUNDED, ROUND }

enum class UiDensity { COMPACT, COMFORTABLE, SPACIOUS }

enum class ChangeHighlight { FILLED, TEXT, OFF }

enum class ChangePalette { GREEN_RED, BLUE_ORANGE, ACCENT }

enum class SizeFormat { AUTO, KILOBYTES, BYTES }

enum class DateStyle { ISO, DAY_FIRST, MONTH_FIRST }

enum class SortKey { NAME, MODIFIED, CREATED, TAKEN, SIZE, TYPE }

/** What to do when a new name already exists in the folder. Overwriting is never an option. */
enum class TakenNamePolicy { BLOCK, ADD_NUMBER }

enum class CopySuffixStyle(val sample: String) {
    UNDERSCORE("_1"),
    DASH("-1"),
    PARENTHESES(" (1)");

    fun format(n: Int): String = sample.replace("1", n.toString())
}

/** Everything the user can configure. Unknown or outdated values fall back to these defaults. */
@Serializable
data class AppSettings(
    // Appearance
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** RGB without alpha. */
    val accent: Int = DEFAULT_ACCENT,
    /** Android 12+: follow the wallpaper instead of [accent]. */
    val useSystemColors: Boolean = true,
    val darkStyle: DarkStyle = DarkStyle.DARK,
    val surfaceTint: SurfaceTint = SurfaceTint.SUBTLE,
    val highContrast: Boolean = false,
    val corners: CornerStyle = CornerStyle.ROUNDED,
    val density: UiDensity = UiDensity.COMFORTABLE,
    val zoomPercent: Int = 100,

    // File list
    val changeHighlight: ChangeHighlight = ChangeHighlight.FILLED,
    val changePalette: ChangePalette = ChangePalette.GREEN_RED,
    val monospacedNames: Boolean = false,
    val showIcons: Boolean = true,
    val showGridLines: Boolean = true,
    val stripedRows: Boolean = false,
    val showSize: Boolean = true,
    val showModified: Boolean = true,
    val sizeFormat: SizeFormat = SizeFormat.AUTO,
    val dateStyle: DateStyle = DateStyle.ISO,
    val sortKey: SortKey = SortKey.NAME,
    val sortDescending: Boolean = false,
    val naturalSort: Boolean = true,
    val foldersFirst: Boolean = true,
    val groupChanged: Boolean = false,

    // Renaming
    val takenNames: TakenNamePolicy = TakenNamePolicy.BLOCK,
    val copySuffix: CopySuffixStyle = CopySuffixStyle.UNDERSCORE,
    val continueNumbering: Boolean = false,
    /** Files with the same name but another extension get the same new name. */
    val keepMatching: Boolean = false,
    val confirmRename: Boolean = false,
    val showResultMessage: Boolean = true,
    val undoLimit: Int = 20,

    // Advanced features, which go beyond names and stay out of the way until asked for
    val allowTransfer: Boolean = false,
    val allowFileChanges: Boolean = false,

    // Startup and window
    val reopenLastFolder: Boolean = false,
    val restoreRules: Boolean = false,
    val alwaysOnTop: Boolean = false,
    val rememberWindow: Boolean = true,
    /** Off, since the app connects to nothing unless asked to. */
    val checkForUpdates: Boolean = false,
    val windowWidth: Int = 1180,
    val windowHeight: Int = 780,
    val windowMaximized: Boolean = false,

    // Toolbar toggles
    val includeSubfolders: Boolean = false,
    val includeHidden: Boolean = false,
    val changedOnly: Boolean = false,
) {
    /** Repairs values that a hand-edited or damaged file could carry. */
    fun sanitized() = copy(
        accent = REPLACED_PRESETS[accent] ?: (accent and 0xFFFFFF),
        zoomPercent = zoomPercent.coerceIn(ZOOM_STEPS.first(), ZOOM_STEPS.last()),
        undoLimit = undoLimit.coerceIn(UNDO_LIMITS.first(), UNDO_LIMITS.last()),
        windowWidth = windowWidth.coerceIn(480, 10_000),
        windowHeight = windowHeight.coerceIn(360, 10_000),
    )

    /** This with the look of [other]: everything on the appearance sheet and nothing else. */
    fun withLookOf(other: AppSettings) = copy(
        themeMode = other.themeMode,
        accent = other.accent,
        useSystemColors = other.useSystemColors,
        darkStyle = other.darkStyle,
        surfaceTint = other.surfaceTint,
        highContrast = other.highContrast,
        corners = other.corners,
        density = other.density,
        zoomPercent = other.zoomPercent,
        changeHighlight = other.changeHighlight,
        changePalette = other.changePalette,
        monospacedNames = other.monospacedNames,
        showIcons = other.showIcons,
        showGridLines = other.showGridLines,
        stripedRows = other.stripedRows,
        showSize = other.showSize,
        showModified = other.showModified,
        sizeFormat = other.sizeFormat,
        dateStyle = other.dateStyle,
    )

    /** Defaults for everything on the settings sheet. The look, the window size and the toolbar toggles stay. */
    fun withDefaultBehavior(defaults: AppSettings) = defaults.withLookOf(this).copy(
        windowWidth = windowWidth,
        windowHeight = windowHeight,
        windowMaximized = windowMaximized,
        includeSubfolders = includeSubfolders,
        includeHidden = includeHidden,
        changedOnly = changedOnly,
    )

    companion object {
        const val DEFAULT_ACCENT = 0x2159B0
        val ZOOM_STEPS = listOf(80, 90, 100, 110, 125, 150)
        /** Presets of the first version with settings; whoever chose one gets its successor. */
        private val REPLACED_PRESETS = mapOf(
            0x2457F0 to DEFAULT_ACCENT,
            0x0F766E to 0x12685C,
            0x2F7D32 to 0x3D7440,
            0x6D28D9 to 0x6A509C,
            0xBE185D to 0xA34468,
            0xB45309 to 0x96590F,
            0x52525B to 0x4A586C,
        )

        val UNDO_LIMITS = listOf(5, 20, 50, 100)
    }
}

/** What was open when the app closed, for the optional restore at startup. */
@Serializable
data class SavedSession(
    val rootRef: String? = null,
    val rootLabel: String? = null,
    val editorMode: EditorMode = EditorMode.SIMPLE,
    val simpleConfig: SimpleConfig = SimpleConfig(),
    val advancedRules: List<RenameRule> = emptyList(),
)

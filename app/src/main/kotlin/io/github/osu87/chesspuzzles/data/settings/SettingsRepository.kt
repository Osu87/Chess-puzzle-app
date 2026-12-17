package io.github.osu87.chesspuzzles.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Light, dark, or whatever the phone is set to. */
enum class ThemeMode(val key: String) {
    System("system"),
    Light("light"),
    Dark("dark"),
    ;

    companion object {
        fun of(key: String?): ThemeMode? = entries.firstOrNull { it.key == key }
    }
}

/**
 * The app's accent colour: buttons, switches, the progress bar. **Proposed**: green (matching the
 * launcher icon) and four others.
 */
enum class AccentColor(val key: String) {
    Green("green"),
    Blue("blue"),
    Purple("purple"),
    Orange("orange"),
    Red("red"),
    ;

    companion object {
        fun of(key: String?): AccentColor? = entries.firstOrNull { it.key == key }
    }
}

/** What runs along the bottom of the rating graph. */
enum class GraphAxis(val key: String) {
    /** Every puzzle gets the same room, so busy days don't bunch up. */
    Puzzles("puzzles"),

    /** Each point sits at the time its puzzle was completed. */
    Dates("dates"),
    ;

    companion object {
        fun of(key: String?): GraphAxis? = entries.firstOrNull { it.key == key }
    }
}

/**
 * Where the board and its buttons sit on the puzzle and analysis screens, in portrait, when the
 * screen has room to spare (**Decided**: a choice; **Proposed**: top by default). The board stays
 * above its buttons in all three. The [key]s are stored and go into export files: never rename one.
 */
enum class BoardPlacement(val key: String) {
    /** At the top, with the free space at the bottom: as before the setting existed. */
    Top("top"),

    /** In the middle, with the same space above and below. */
    Centre("centre"),

    /** Against the bottom edge, with the free space at the top: easier to reach with a thumb. */
    Bottom("bottom"),
    ;

    companion object {
        fun of(key: String?): BoardPlacement? = entries.firstOrNull { it.key == key }
    }
}

/**
 * What starts an arrow on the puzzle and analysis boards (**Decided**: a choice of hold, double
 * tap, or both; **Proposed**: both by default, and no "off"). The [key]s are stored and go into
 * export files: never rename one.
 */
enum class ArrowGesture(val key: String) {
    /** Holding a piece down. */
    Hold("hold"),

    /** Tapping a piece twice. */
    DoubleTap("double_tap"),

    /** Either. */
    Both("both"),
    ;

    companion object {
        fun of(key: String?): ArrowGesture? = entries.firstOrNull { it.key == key }
    }
}

/** The player's settings. The defaults are the owner's decisions in TODO.md, or marked **Proposed**. */
data class Settings(
    /** Letters and numbers along the board's edges. **Decided**: shown by default. */
    val showCoordinates: Boolean = true,
    /** Pieces slide to their squares. **Decided**: on by default. */
    val animatePieces: Boolean = true,
    /**
     * Failed puzzles come back on the review list. **Decided**: on by default. While it's off no
     * review puzzle, button, count or list appears; failed puzzles are still recorded.
     */
    val reviewsEnabled: Boolean = true,
    /** The board theme's id (see `BoardThemes`). **Proposed**: brown by default. */
    val boardThemeId: String = DEFAULT_BOARD_THEME,
    /** The piece set's id, a folder under `assets/pieces`. Cburnett by default: `defaultSet` in its index. */
    val pieceSetId: String = DEFAULT_PIECE_SET,
    /** **Proposed**: follows the phone by default. */
    val themeMode: ThemeMode = ThemeMode.System,
    /** **Proposed**: green by default. */
    val accent: AccentColor = AccentColor.Green,
    /**
     * Material You: the colours come from the phone's wallpaper (Android 12 and later only; ignored
     * before that). It replaces [accent] while on. **Proposed**: off by default.
     */
    val dynamicColor: Boolean = false,
    /** Move and capture sounds. **Decided**: off by default. */
    val sounds: Boolean = false,
    /** A short vibration on each move. **Decided**: off by default. */
    val vibration: Boolean = false,
    /**
     * What runs along the bottom of the rating graph (**Decided**: a choice of both). **Proposed**:
     * puzzles first; the choice is remembered.
     */
    val graphAxis: GraphAxis = GraphAxis.Puzzles,
    /** Where the board goes when there is room to spare. **Proposed**: at the top, as before. */
    val boardPlacement: BoardPlacement = BoardPlacement.Top,
    /** What starts an arrow on the board. **Proposed**: a hold or a double tap, both. */
    val arrowGesture: ArrowGesture = ArrowGesture.Both,
) {
    companion object {
        const val DEFAULT_BOARD_THEME = "brown"
        const val DEFAULT_PIECE_SET = "cburnett"
    }
}

/** One change the player makes on the Settings screen. */
sealed interface SettingChange {
    data class ShowCoordinates(val on: Boolean) : SettingChange
    data class AnimatePieces(val on: Boolean) : SettingChange
    data class ReviewsEnabled(val on: Boolean) : SettingChange
    data class BoardTheme(val id: String) : SettingChange
    data class PieceSet(val id: String) : SettingChange
    data class Mode(val mode: ThemeMode) : SettingChange
    data class Accent(val accent: AccentColor) : SettingChange
    data class DynamicColor(val on: Boolean) : SettingChange
    data class Sounds(val on: Boolean) : SettingChange
    data class Vibration(val on: Boolean) : SettingChange
    data class RatingGraphAxis(val axis: GraphAxis) : SettingChange
    data class BoardPosition(val placement: BoardPlacement) : SettingChange
    data class DrawArrowsWith(val gesture: ArrowGesture) : SettingChange
}

/**
 * Keeps [Settings] in DataStore Preferences. A change shows in [settings] at once. A stored value
 * that is not one of the known ones (a theme or piece set that a later version dropped, say) reads
 * as the default.
 *
 * @param boardThemeIds the board themes there are (`BoardThemes.ids`)
 * @param pieceSetIds the piece sets there are (`PieceSetCatalog.SHIPPED_IDS`)
 */
class SettingsRepository(
    private val store: DataStore<Preferences>,
    private val boardThemeIds: Set<String>,
    private val pieceSetIds: Set<String>,
) {

    val settings: Flow<Settings> = store.data.map { prefs ->
        Settings(
            showCoordinates = prefs[SHOW_COORDINATES] ?: DEFAULTS.showCoordinates,
            animatePieces = prefs[ANIMATE_PIECES] ?: DEFAULTS.animatePieces,
            reviewsEnabled = prefs[REVIEWS_ENABLED] ?: DEFAULTS.reviewsEnabled,
            boardThemeId = prefs[BOARD_THEME]?.takeIf { it in boardThemeIds } ?: DEFAULTS.boardThemeId,
            pieceSetId = prefs[PIECE_SET]?.takeIf { it in pieceSetIds } ?: DEFAULTS.pieceSetId,
            themeMode = ThemeMode.of(prefs[THEME_MODE]) ?: DEFAULTS.themeMode,
            accent = AccentColor.of(prefs[ACCENT]) ?: DEFAULTS.accent,
            dynamicColor = prefs[DYNAMIC_COLOR] ?: DEFAULTS.dynamicColor,
            sounds = prefs[SOUNDS] ?: DEFAULTS.sounds,
            vibration = prefs[VIBRATION] ?: DEFAULTS.vibration,
            graphAxis = GraphAxis.of(prefs[GRAPH_AXIS]) ?: DEFAULTS.graphAxis,
            boardPlacement = BoardPlacement.of(prefs[BOARD_POSITION]) ?: DEFAULTS.boardPlacement,
            arrowGesture = ArrowGesture.of(prefs[ARROW_GESTURE]) ?: DEFAULTS.arrowGesture,
        )
    }.distinctUntilChanged()

    suspend fun setShowCoordinates(show: Boolean) {
        store.edit { it[SHOW_COORDINATES] = show }
    }

    suspend fun setAnimatePieces(animate: Boolean) {
        store.edit { it[ANIMATE_PIECES] = animate }
    }

    suspend fun setReviewsEnabled(enabled: Boolean) {
        store.edit { it[REVIEWS_ENABLED] = enabled }
    }

    /** Ignored unless [id] is one of the known board themes. */
    suspend fun setBoardTheme(id: String) {
        if (id in boardThemeIds) store.edit { it[BOARD_THEME] = id }
    }

    /** Ignored unless [id] is one of the known piece sets. */
    suspend fun setPieceSet(id: String) {
        if (id in pieceSetIds) store.edit { it[PIECE_SET] = id }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        store.edit { it[THEME_MODE] = mode.key }
    }

    suspend fun setAccent(accent: AccentColor) {
        store.edit { it[ACCENT] = accent.key }
    }

    suspend fun setDynamicColor(on: Boolean) {
        store.edit { it[DYNAMIC_COLOR] = on }
    }

    suspend fun setSounds(on: Boolean) {
        store.edit { it[SOUNDS] = on }
    }

    suspend fun setVibration(on: Boolean) {
        store.edit { it[VIBRATION] = on }
    }

    suspend fun setGraphAxis(axis: GraphAxis) {
        store.edit { it[GRAPH_AXIS] = axis.key }
    }

    suspend fun setBoardPlacement(placement: BoardPlacement) {
        store.edit { it[BOARD_POSITION] = placement.key }
    }

    suspend fun setArrowGesture(gesture: ArrowGesture) {
        store.edit { it[ARROW_GESTURE] = gesture.key }
    }

    /** Saves [change]. */
    suspend fun apply(change: SettingChange) {
        when (change) {
            is SettingChange.ShowCoordinates -> setShowCoordinates(change.on)
            is SettingChange.AnimatePieces -> setAnimatePieces(change.on)
            is SettingChange.ReviewsEnabled -> setReviewsEnabled(change.on)
            is SettingChange.BoardTheme -> setBoardTheme(change.id)
            is SettingChange.PieceSet -> setPieceSet(change.id)
            is SettingChange.Mode -> setThemeMode(change.mode)
            is SettingChange.Accent -> setAccent(change.accent)
            is SettingChange.DynamicColor -> setDynamicColor(change.on)
            is SettingChange.Sounds -> setSounds(change.on)
            is SettingChange.Vibration -> setVibration(change.on)
            is SettingChange.RatingGraphAxis -> setGraphAxis(change.axis)
            is SettingChange.BoardPosition -> setBoardPlacement(change.placement)
            is SettingChange.DrawArrowsWith -> setArrowGesture(change.gesture)
        }
    }

    /**
     * The settings as name to value, for an export file. The names are the stored ones, which
     * never change, and every setting is written, defaults included.
     */
    suspend fun toExportMap(): Map<String, String> {
        val current = settings.first()
        return mapOf(
            SHOW_COORDINATES.name to current.showCoordinates.toString(),
            ANIMATE_PIECES.name to current.animatePieces.toString(),
            REVIEWS_ENABLED.name to current.reviewsEnabled.toString(),
            BOARD_THEME.name to current.boardThemeId,
            PIECE_SET.name to current.pieceSetId,
            THEME_MODE.name to current.themeMode.key,
            ACCENT.name to current.accent.key,
            DYNAMIC_COLOR.name to current.dynamicColor.toString(),
            SOUNDS.name to current.sounds.toString(),
            VIBRATION.name to current.vibration.toString(),
            GRAPH_AXIS.name to current.graphAxis.key,
            BOARD_POSITION.name to current.boardPlacement.key,
            ARROW_GESTURE.name to current.arrowGesture.key,
        )
    }

    /**
     * Puts back settings read from an export file ([toExportMap]), in one write. A name or value it
     * doesn't know is skipped, and a setting the file leaves out keeps its current value.
     */
    suspend fun restoreFromExportMap(values: Map<String, String>) {
        fun flag(name: String): Boolean? = when (values[name]) {
            "true" -> true
            "false" -> false
            else -> null
        }
        store.edit { prefs ->
            for (key in listOf(SHOW_COORDINATES, ANIMATE_PIECES, REVIEWS_ENABLED, DYNAMIC_COLOR, SOUNDS, VIBRATION)) {
                flag(key.name)?.let { prefs[key] = it }
            }
            values[BOARD_THEME.name]?.takeIf { it in boardThemeIds }?.let { prefs[BOARD_THEME] = it }
            values[PIECE_SET.name]?.takeIf { it in pieceSetIds }?.let { prefs[PIECE_SET] = it }
            ThemeMode.of(values[THEME_MODE.name])?.let { prefs[THEME_MODE] = it.key }
            AccentColor.of(values[ACCENT.name])?.let { prefs[ACCENT] = it.key }
            GraphAxis.of(values[GRAPH_AXIS.name])?.let { prefs[GRAPH_AXIS] = it.key }
            BoardPlacement.of(values[BOARD_POSITION.name])?.let { prefs[BOARD_POSITION] = it.key }
            ArrowGesture.of(values[ARROW_GESTURE.name])?.let { prefs[ARROW_GESTURE] = it.key }
        }
    }

    /** Forgets every setting, so that all read as their defaults. */
    suspend fun resetAll() {
        store.edit { it.clear() }
    }

    companion object {
        val DEFAULTS = Settings()
        private val SHOW_COORDINATES = booleanPreferencesKey("show_coordinates")
        private val ANIMATE_PIECES = booleanPreferencesKey("animate_pieces")
        private val REVIEWS_ENABLED = booleanPreferencesKey("reviews_enabled")
        internal val BOARD_THEME = stringPreferencesKey("board_theme")
        internal val PIECE_SET = stringPreferencesKey("piece_set")
        internal val THEME_MODE = stringPreferencesKey("theme_mode")
        internal val ACCENT = stringPreferencesKey("accent")
        private val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        private val SOUNDS = booleanPreferencesKey("sounds")
        private val VIBRATION = booleanPreferencesKey("vibration")
        internal val GRAPH_AXIS = stringPreferencesKey("graph_axis")

        /** Added in v1.0.0: export files from before have no value, and it keeps its own. */
        internal val BOARD_POSITION = stringPreferencesKey("board_position")

        /** Added in v1.0.0: export files from before have no value, and it keeps its own. */
        internal val ARROW_GESTURE = stringPreferencesKey("arrow_gesture")
    }
}

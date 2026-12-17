package io.github.osu87.chesspuzzles.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import io.github.osu87.chesspuzzles.ui.board.BoardThemes
import io.github.osu87.chesspuzzles.ui.board.PieceSetCatalog
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.TemporaryFolder

/** The settings in a real DataStore file: defaults, each value saved and read back, and bad values. */
class SettingsRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scopes = ArrayList<CoroutineScope>()

    @AfterTest
    fun closeStores() {
        scopes.forEach { it.cancel() }
    }

    private fun file() = File(folder.root, "settings.preferences_pb")

    /** A DataStore on the test's file. Only one may be open on a file at a time: [close] the last one first. */
    private fun store(): DataStore<Preferences> {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scopes += scope
        return PreferenceDataStoreFactory.create(scope = scope, produceFile = ::file)
    }

    private fun repository(store: DataStore<Preferences> = store()) =
        SettingsRepository(store, BoardThemes.ids, PieceSetCatalog.SHIPPED_IDS.toSet())

    private fun closeAll() {
        scopes.forEach { it.cancel() }
        scopes.clear()
    }

    private fun SettingsRepository.current() = runBlocking { settings.first() }

    @Test
    fun `a new install has the defaults`() {
        val settings = repository().current()
        assertEquals(Settings(), settings)
        assertEquals(true, settings.showCoordinates)
        assertEquals(true, settings.animatePieces)
        assertEquals(true, settings.reviewsEnabled)
        assertEquals("brown", settings.boardThemeId)
        assertEquals(BoardThemes.Default.id, settings.boardThemeId)
        assertEquals("cburnett", settings.pieceSetId)
        assertEquals(ThemeMode.System, settings.themeMode)
        assertEquals(AccentColor.Green, settings.accent)
        assertEquals(false, settings.dynamicColor)
        // Decided: sounds and vibration are off by default.
        assertEquals(false, settings.sounds)
        assertEquals(false, settings.vibration)
        // Proposed: the board at the top, as before the setting existed.
        assertEquals(BoardPlacement.Top, settings.boardPlacement)
        // Proposed: arrows start with a hold or a double tap, both.
        assertEquals(ArrowGesture.Both, settings.arrowGesture)
    }

    @Test
    fun `the default piece set is the catalog's`() {
        val catalog = PieceSetCatalog.parse(File("src/main/assets/pieces/index.json").readText())
        assertEquals(catalog.defaultSet, Settings.DEFAULT_PIECE_SET)
    }

    @Test
    fun `every value is kept, also by a new repository on the same file`() {
        val changed = Settings(
            showCoordinates = false,
            animatePieces = false,
            reviewsEnabled = false,
            boardThemeId = "wood",
            pieceSetId = "celtic",
            themeMode = ThemeMode.Dark,
            accent = AccentColor.Purple,
            dynamicColor = true,
            sounds = true,
            vibration = true,
        )
        val first = repository()
        runBlocking {
            first.setShowCoordinates(false)
            first.setAnimatePieces(false)
            first.setReviewsEnabled(false)
            first.setBoardTheme("wood")
            first.setPieceSet("celtic")
            first.setThemeMode(ThemeMode.Dark)
            first.setAccent(AccentColor.Purple)
            first.setDynamicColor(true)
            first.setSounds(true)
            first.setVibration(true)
        }
        assertEquals(changed, first.current())

        closeAll()
        assertEquals(changed, repository().current())
    }

    @Test
    fun `each choice of each setting round-trips through apply`() {
        val repository = repository()
        for (id in BoardThemes.ids) {
            runBlocking { repository.apply(SettingChange.BoardTheme(id)) }
            assertEquals(id, repository.current().boardThemeId)
        }
        for (id in PieceSetCatalog.SHIPPED_IDS) {
            runBlocking { repository.apply(SettingChange.PieceSet(id)) }
            assertEquals(id, repository.current().pieceSetId)
        }
        for (mode in ThemeMode.entries) {
            runBlocking { repository.apply(SettingChange.Mode(mode)) }
            assertEquals(mode, repository.current().themeMode)
        }
        for (accent in AccentColor.entries) {
            runBlocking { repository.apply(SettingChange.Accent(accent)) }
            assertEquals(accent, repository.current().accent)
        }
        for (on in listOf(true, false)) {
            runBlocking {
                repository.apply(SettingChange.ShowCoordinates(on))
                repository.apply(SettingChange.AnimatePieces(on))
                repository.apply(SettingChange.ReviewsEnabled(on))
                repository.apply(SettingChange.DynamicColor(on))
                repository.apply(SettingChange.Sounds(on))
                repository.apply(SettingChange.Vibration(on))
            }
            val settings = repository.current()
            assertEquals(
                listOf(on, on, on, on, on, on),
                with(settings) { listOf(showCoordinates, animatePieces, reviewsEnabled, dynamicColor, sounds, vibration) },
            )
        }
    }

    @Test
    fun `unknown stored values read as the defaults`() {
        val store = store()
        runBlocking {
            store.edit {
                it[SettingsRepository.BOARD_THEME] = "marble"
                it[SettingsRepository.PIECE_SET] = "merida"
                it[SettingsRepository.THEME_MODE] = "sepia"
                it[SettingsRepository.ACCENT] = "chartreuse"
                it[SettingsRepository.GRAPH_AXIS] = "weeks"
                it[SettingsRepository.BOARD_POSITION] = "middle"
                it[SettingsRepository.ARROW_GESTURE] = "long_press"
                it[booleanPreferencesKey("sounds")] = true
            }
        }
        val settings = repository(store).current()
        assertEquals(Settings(sounds = true), settings)
    }

    @Test
    fun `unknown choices are not saved`() {
        val repository = repository()
        runBlocking {
            repository.setBoardTheme("wood")
            repository.setBoardTheme("marble")
            repository.setPieceSet("fantasy")
            repository.setPieceSet("alpha")
        }
        assertEquals("wood", repository.current().boardThemeId)
        assertEquals("fantasy", repository.current().pieceSetId)
    }

    @Test
    fun `reset brings back every default`() {
        val repository = repository()
        runBlocking {
            repository.setBoardTheme("teal")
            repository.setSounds(true)
            repository.setThemeMode(ThemeMode.Light)
            repository.resetAll()
        }
        assertEquals(Settings(), repository.current())
    }

    @Test
    fun `the stored names of the choices never change`() {
        assertEquals(listOf("system", "light", "dark"), ThemeMode.entries.map { it.key })
        assertEquals(listOf("green", "blue", "purple", "orange", "red"), AccentColor.entries.map { it.key })
        assertEquals(null, ThemeMode.of("nope"))
        assertEquals(null, AccentColor.of(null))
        assertEquals(listOf("puzzles", "dates"), GraphAxis.entries.map { it.key })
        assertEquals(null, GraphAxis.of("weeks"))
        // Stored in DataStore and in export files.
        assertEquals("board_position", SettingsRepository.BOARD_POSITION.name)
        assertEquals(listOf("top", "centre", "bottom"), BoardPlacement.entries.map { it.key })
        assertEquals(null, BoardPlacement.of("center"))
        assertEquals(null, BoardPlacement.of(null))
        assertEquals("arrow_gesture", SettingsRepository.ARROW_GESTURE.name)
        assertEquals(listOf("hold", "double_tap", "both"), ArrowGesture.entries.map { it.key })
        assertEquals(null, ArrowGesture.of("off"))
        assertEquals(null, ArrowGesture.of(null))
    }

    @Test
    fun `settings go into an export file and come back from it`() {
        val wanted = Settings(
            showCoordinates = false, animatePieces = false, reviewsEnabled = false, boardThemeId = "wood",
            pieceSetId = "fantasy", themeMode = ThemeMode.Dark, accent = AccentColor.Red, dynamicColor = true,
            sounds = true, vibration = true, graphAxis = GraphAxis.Dates, boardPlacement = BoardPlacement.Centre,
            arrowGesture = ArrowGesture.DoubleTap,
        )
        val first = repository()
        val map = runBlocking {
            first.apply(SettingChange.ShowCoordinates(false))
            first.apply(SettingChange.AnimatePieces(false))
            first.apply(SettingChange.ReviewsEnabled(false))
            first.apply(SettingChange.BoardTheme("wood"))
            first.apply(SettingChange.PieceSet("fantasy"))
            first.apply(SettingChange.Mode(ThemeMode.Dark))
            first.apply(SettingChange.Accent(AccentColor.Red))
            first.apply(SettingChange.DynamicColor(true))
            first.apply(SettingChange.Sounds(true))
            first.apply(SettingChange.Vibration(true))
            first.apply(SettingChange.RatingGraphAxis(GraphAxis.Dates))
            first.apply(SettingChange.BoardPosition(BoardPlacement.Centre))
            first.apply(SettingChange.DrawArrowsWith(ArrowGesture.DoubleTap))
            first.toExportMap()
        }
        assertEquals(wanted, first.current())
        assertEquals(13, map.size)
        assertEquals("double_tap", map["arrow_gesture"])
        assertEquals("centre", map["board_position"])
        assertEquals("dates", map["graph_axis"])
        assertEquals("false", map["show_coordinates"])
        runBlocking { first.resetAll() }
        assertEquals(Settings(), first.current())
        runBlocking { first.restoreFromExportMap(map) }
        assertEquals(wanted, first.current())
    }

    @Test
    fun `unknown names and values in an export file are skipped`() {
        val repository = repository()
        runBlocking {
            repository.setSounds(true)
            repository.restoreFromExportMap(
                mapOf(
                    "board_theme" to "marble", "accent" to "blue", "sounds" to "maybe", "graph_axis" to "weeks",
                    "boardCoordinates" to "false", "show_coordinates" to "TRUE",
                ),
            )
        }
        // Only the accent was a known name with a known value; the rest keep their values.
        assertEquals(Settings(sounds = true, accent = AccentColor.Blue), repository.current())
    }

    @Test
    fun `each board position is kept, also by a new repository on the same file`() {
        for (placement in listOf(BoardPlacement.Bottom, BoardPlacement.Centre, BoardPlacement.Top, BoardPlacement.Bottom)) {
            runBlocking { repository().apply(SettingChange.BoardPosition(placement)) }
            closeAll()
            assertEquals(placement, repository().current().boardPlacement)
            closeAll()
        }
    }

    @Test
    fun `an export file from before the board position keeps the default, or the value already chosen`() {
        val repository = repository()
        // What v0.7.0 to v0.9.x wrote: every setting but the board position.
        val old = runBlocking { repository.toExportMap() } - "board_position" - "arrow_gesture" + ("accent" to "red")
        assertEquals(11, old.size)
        runBlocking { repository.restoreFromExportMap(old) }
        assertEquals(Settings(accent = AccentColor.Red), repository.current())

        runBlocking {
            repository.apply(SettingChange.BoardPosition(BoardPlacement.Bottom))
            repository.restoreFromExportMap(old)
        }
        assertEquals(BoardPlacement.Bottom, repository.current().boardPlacement)
        runBlocking { repository.restoreFromExportMap(mapOf("board_position" to "middle")) }
        assertEquals(BoardPlacement.Bottom, repository.current().boardPlacement, "an unknown value is skipped")
        runBlocking { repository.restoreFromExportMap(mapOf("board_position" to "top")) }
        assertEquals(BoardPlacement.Top, repository.current().boardPlacement)
    }

    @Test
    fun `the rating graph starts on puzzles and remembers dates`() {
        val repository = repository()
        assertEquals(GraphAxis.Puzzles, repository.current().graphAxis)
        runBlocking { repository.apply(SettingChange.RatingGraphAxis(GraphAxis.Dates)) }
        assertEquals(GraphAxis.Dates, repository.current().graphAxis)
        closeAll()
        assertEquals(GraphAxis.Dates, repository().current().graphAxis)
    }

    @Test
    fun `each arrow gesture is kept, also by a new repository on the same file`() {
        for (gesture in listOf(ArrowGesture.Hold, ArrowGesture.DoubleTap, ArrowGesture.Both, ArrowGesture.Hold)) {
            runBlocking { repository().apply(SettingChange.DrawArrowsWith(gesture)) }
            closeAll()
            assertEquals(gesture, repository().current().arrowGesture)
            closeAll()
        }
    }

    @Test
    fun `an export file from before the arrow gesture keeps the default, or the value already chosen`() {
        val repository = repository()
        // What v0.7.0 to v1.0.0 before arrows wrote: every setting but the arrow gesture.
        val old = runBlocking { repository.toExportMap() } - "arrow_gesture" + ("accent" to "red")
        assertEquals(12, old.size)
        runBlocking { repository.restoreFromExportMap(old) }
        assertEquals(Settings(accent = AccentColor.Red), repository.current())
        assertEquals(ArrowGesture.Both, repository.current().arrowGesture)

        runBlocking {
            repository.apply(SettingChange.DrawArrowsWith(ArrowGesture.Hold))
            repository.restoreFromExportMap(old)
        }
        assertEquals(ArrowGesture.Hold, repository.current().arrowGesture)
        runBlocking { repository.restoreFromExportMap(mapOf("arrow_gesture" to "off")) }
        assertEquals(ArrowGesture.Hold, repository.current().arrowGesture, "an unknown value is skipped")
        runBlocking { repository.restoreFromExportMap(mapOf("arrow_gesture" to "double_tap")) }
        assertEquals(ArrowGesture.DoubleTap, repository.current().arrowGesture)
    }
}

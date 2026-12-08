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
}

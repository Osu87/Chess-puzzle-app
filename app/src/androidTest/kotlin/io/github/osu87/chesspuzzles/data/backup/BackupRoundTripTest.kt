package io.github.osu87.chesspuzzles.data.backup

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.osu87.chesspuzzles.core.backup.ProgressExport
import io.github.osu87.chesspuzzles.core.backup.ProgressExportFormat
import io.github.osu87.chesspuzzles.core.backup.progressDifferences
import io.github.osu87.chesspuzzles.core.backup.sameProgress
import io.github.osu87.chesspuzzles.core.model.Puzzle
import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import io.github.osu87.chesspuzzles.data.progress.MadeUpHistory
import io.github.osu87.chesspuzzles.data.progress.ProgressDatabase
import io.github.osu87.chesspuzzles.data.progress.ProgressRepository
import io.github.osu87.chesspuzzles.data.settings.AccentColor
import io.github.osu87.chesspuzzles.data.settings.ArrowGesture
import io.github.osu87.chesspuzzles.data.settings.BoardPlacement
import io.github.osu87.chesspuzzles.data.settings.GraphAxis
import io.github.osu87.chesspuzzles.data.settings.Settings
import io.github.osu87.chesspuzzles.data.settings.SettingsRepository
import io.github.osu87.chesspuzzles.ui.board.BoardThemes
import io.github.osu87.chesspuzzles.ui.board.PieceSetCatalog
import io.github.osu87.chesspuzzles.ui.stats.StatsSummary
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.ZoneId
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * v0.7.0's "Done when": export, clear the app's data, import, and every statistic matches. With
 * real Room and DataStore files on the device, a made-up history of a few hundred puzzles.
 */
@RunWith(AndroidJUnit4::class)
class BackupRoundTripTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val databaseName = "backup-test.db"
    private val folder = File(context.filesDir, "backup-test")
    private val settingsFile = File(folder, "settings.preferences_pb")
    private val safetyCopy = File(folder, "backups/before-import.json")
    private val zone: ZoneId = ZoneId.of("Europe/Stockholm")
    private val now = 1_796_000_000_000L // 2026-11-30

    private var database: ProgressDatabase? = null
    private var scope: CoroutineScope? = null
    private lateinit var progress: ProgressRepository
    private lateinit var settings: SettingsRepository
    private lateinit var backups: ProgressBackups

    @Before
    fun start() {
        wipe()
        open()
    }

    @After
    fun finish() {
        wipe()
    }

    private fun open() {
        val db = ProgressDatabase.open(context, databaseName).also { database = it }
        progress = ProgressRepository(db) { zone }
        val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scope = it }
        val store = PreferenceDataStoreFactory.create(scope = storeScope, produceFile = { settingsFile })
        settings = SettingsRepository(store, BoardThemes.ids, PieceSetCatalog.SHIPPED_IDS.toSet())
        backups = ProgressBackups(progress, settings, safetyCopy, appVersion = "0.7.0-test", now = { now })
    }

    /** Clears the app's data, as far as this test's files go: the database, the settings, the safety copy. */
    private fun wipe() {
        database?.close()
        database = null
        scope?.cancel()
        scope = null
        // Only one DataStore may be open on a file: let the last one close.
        Thread.sleep(100)
        context.deleteDatabase(databaseName)
        folder.deleteRecursively()
        assertFalse(context.getDatabasePath(databaseName).exists())
    }

    private val themes = listOf("fork", "pin", "mateIn1", "mateIn2", "endgame", "rookEndgame", "short", "long", "middlegame")

    /** A made-up history (as Settings offers in debug builds), written through the repository. */
    private fun madeUpHistory(): MadeUpHistory.Result = runBlocking {
        var next = 0
        val random = Random(70)
        val history = MadeUpHistory.generate(count = 400, days = 120, endEpochMs = now, zone = zone, random = Random(2026)) { rating ->
            val id = "t" + (next++).toString().padStart(5, '0')
            Puzzle(
                id, "8/8/8/8/8/8/8/8 w - - 0 1", listOf("a2a3", "a7a6"), rating + random.nextInt(-150, 150), 80, 90, 1000,
                themes.shuffled(random).take(random.nextInt(1, 4)), listOf("Sicilian_Defense").take(random.nextInt(0, 2)), "",
            )
        }
        progress.replaceAll(history.rating, history.attempts)
        history
    }

    private fun summary(): StatsSummary = runBlocking {
        StatsSummary.of(progress.allAttempts(), progress.currentPeriodCounts(), progress.currentRating(), zone, now)
    }

    private fun exportBytes(): ByteArray = runBlocking {
        ByteArrayOutputStream().also { backups.export(it) }.toByteArray()
    }

    private fun read(bytes: ByteArray): LoadResult = runBlocking { backups.read(ByteArrayInputStream(bytes)) }

    @Test
    fun exportClearImportAndEveryStatisticMatches() = runBlocking {
        val history = madeUpHistory()
        settings.setGraphAxis(GraphAxis.Dates)
        settings.setAccent(AccentColor.Purple)
        settings.setSounds(true)
        settings.setBoardPlacement(BoardPlacement.Bottom)
        settings.setArrowGesture(ArrowGesture.Hold)
        val before = backups.currentExport()
        val summaryBefore = summary()
        val countsBefore = progress.currentPeriodCounts()
        val settingsBefore = settings.settings.first()
        assertTrue(before.attempts.size > 300, "${before.attempts.size} attempts")
        assertEquals(history.rating, before.playerRating)

        val file = exportBytes()

        wipe()
        open()
        assertEquals(PlayerRating.NEW_PLAYER, progress.currentRating())
        assertEquals(emptyList(), progress.allAttempts())
        assertEquals(Settings(), settings.settings.first())

        val loaded = assertIs<LoadResult.Loaded>(read(file)).export
        backups.replaceWith(loaded)

        val after = backups.currentExport()
        assertTrue(sameProgress(before, after), progressDifferences(before, after).joinToString())
        assertEquals(before.attempts, after.attempts) // the same order too
        assertEquals(before.playerRating, after.playerRating)
        // Every statistic: the whole summary (graph, counts, streaks, tries, themes, saved history).
        assertEquals(summaryBefore, summary())
        assertEquals(countsBefore, progress.currentPeriodCounts())
        assertEquals(settingsBefore, settings.settings.first())
        // The safety copy holds what was there before the import: nothing.
        val safety = assertIs<LoadResult.Loaded>(backups.readSafetyCopy()).export
        assertEquals(emptyList(), safety.attempts)
        assertEquals(PlayerRating.NEW_PLAYER, safety.playerRating)
    }

    @Test
    fun aFileFromBeforeTheBoardPositionSettingStillLoadsAndTheSettingKeepsItsDefault() = runBlocking {
        madeUpHistory()
        settings.setAccent(AccentColor.Blue)
        val new = String(exportBytes(), Charsets.UTF_8)
        assertTrue(new.contains("\"board_position\": \"top\""), new.take(600))
        // A file from v0.7.0 to v0.9.x: the same, without the board position.
        val old = new.replace(Regex(",?\\s*\"board_position\": \"top\""), "")
        assertFalse(old.contains("board_position"))
        val before = backups.currentExport()

        wipe()
        open()
        backups.replaceWith(assertIs<LoadResult.Loaded>(read(old.toByteArray())).export)
        assertTrue(sameProgress(before, backups.currentExport()))
        assertEquals(Settings(accent = AccentColor.Blue), settings.settings.first())
        assertEquals(BoardPlacement.Top, settings.settings.first().boardPlacement)

        // On a phone where it was already chosen, a file without it leaves it as it is.
        settings.setBoardPlacement(BoardPlacement.Centre)
        backups.replaceWith(assertIs<LoadResult.Loaded>(read(old.toByteArray())).export)
        assertEquals(BoardPlacement.Centre, settings.settings.first().boardPlacement)
    }

    @Test
    fun theBoardPositionGoesIntoANewFileAndComesBack() = runBlocking {
        for (placement in BoardPlacement.entries) {
            settings.setBoardPlacement(placement)
            val file = exportBytes()
            assertTrue(String(file, Charsets.UTF_8).contains("\"board_position\": \"${placement.key}\""))
            settings.resetAll()
            assertEquals(BoardPlacement.Top, settings.settings.first().boardPlacement)
            backups.replaceWith(assertIs<LoadResult.Loaded>(read(file)).export)
            assertEquals(placement, settings.settings.first().boardPlacement)
        }
    }

    @Test
    fun aFileFromBeforeTheArrowSettingStillLoadsAndTheSettingKeepsItsValue() = runBlocking {
        madeUpHistory()
        settings.setAccent(AccentColor.Blue)
        val new = String(exportBytes(), Charsets.UTF_8)
        assertTrue(new.contains("\"arrow_gesture\": \"both\""), new.take(700))
        // A file from before arrows: the same, without the arrow setting.
        val old = new.replace(Regex(",?\\s*\"arrow_gesture\": \"both\""), "")
        assertFalse(old.contains("arrow_gesture"))
        val before = backups.currentExport()

        wipe()
        open()
        backups.replaceWith(assertIs<LoadResult.Loaded>(read(old.toByteArray())).export)
        assertTrue(sameProgress(before, backups.currentExport()))
        assertEquals(Settings(accent = AccentColor.Blue), settings.settings.first())
        assertEquals(ArrowGesture.Both, settings.settings.first().arrowGesture)

        // On a phone where it was already chosen, a file without it leaves it as it is.
        settings.setArrowGesture(ArrowGesture.DoubleTap)
        backups.replaceWith(assertIs<LoadResult.Loaded>(read(old.toByteArray())).export)
        assertEquals(ArrowGesture.DoubleTap, settings.settings.first().arrowGesture)
    }

    @Test
    fun theArrowSettingGoesIntoANewFileAndComesBack() = runBlocking {
        for (gesture in ArrowGesture.entries) {
            settings.setArrowGesture(gesture)
            val file = exportBytes()
            assertTrue(String(file, Charsets.UTF_8).contains("\"arrow_gesture\": \"${gesture.key}\""))
            settings.resetAll()
            assertEquals(ArrowGesture.Both, settings.settings.first().arrowGesture)
            backups.replaceWith(assertIs<LoadResult.Loaded>(read(file)).export)
            assertEquals(gesture, settings.settings.first().arrowGesture)
        }
    }

    @Test
    fun importingKeepsASafetyCopyThatCanBePutBack() = runBlocking {
        madeUpHistory()
        val mine = backups.currentExport()
        val other = ProgressExport(now, "0.7.0", PlayerRating(1800.0, 60.0, 0.06), mine.attempts.take(10).map { it.copy(playerRatingAfter = 1800.0) })
        assertFalse(backups.hasSafetyCopy())

        backups.replaceWith(other)
        assertTrue(backups.hasSafetyCopy())
        assertEquals(10, progress.allAttempts().size)
        val safety = assertIs<LoadResult.Loaded>(backups.readSafetyCopy()).export
        assertTrue(sameProgress(mine, safety))

        backups.replaceWith(safety)
        assertTrue(sameProgress(mine, backups.currentExport()))
        assertEquals(StatsSummary.of(mine.attempts, progress.currentPeriodCounts(), mine.playerRating, zone, now), summary())
    }

    @Test
    fun aBadFileIsRefusedAndLeavesTheProgressAlone() = runBlocking {
        madeUpHistory()
        val before = backups.currentExport()
        val good = String(exportBytes(), Charsets.UTF_8)

        assertEquals(LoadResult.Failed(LoadFailure.WrongFormat), read("""{"hello": "world"}""".toByteArray()))
        assertEquals(LoadResult.Failed(LoadFailure.WrongFormat), read(ByteArray(0)))
        assertEquals(LoadResult.Failed(LoadFailure.WrongFormat), read(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte())))
        val newer = good.replaceFirst("\"formatVersion\": ${ProgressExportFormat.CURRENT_VERSION}", "\"formatVersion\": 99")
        assertEquals(LoadResult.Failed(LoadFailure.NewerVersion(99)), read(newer.toByteArray()))
        val damaged = good.replaceFirst("\"tries\": ", "\"tries\": -")
        assertIs<LoadFailure.Damaged>(assertIs<LoadResult.Failed>(read(damaged.toByteArray())).failure)
        val cut = good.substring(0, good.length / 2)
        assertIs<LoadFailure.Damaged>(assertIs<LoadResult.Failed>(read(cut.toByteArray())).failure)

        assertTrue(sameProgress(before, backups.currentExport()))
        assertFalse(backups.hasSafetyCopy())
    }
}

package io.github.osu87.chesspuzzles.ui.settings

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.osu87.chesspuzzles.core.backup.ProgressExport
import io.github.osu87.chesspuzzles.core.backup.ProgressExportFormat
import io.github.osu87.chesspuzzles.core.model.PuzzleAttempt
import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin
import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import io.github.osu87.chesspuzzles.data.backup.ProgressBackups
import io.github.osu87.chesspuzzles.data.progress.ProgressDatabase
import io.github.osu87.chesspuzzles.data.progress.ProgressRepository
import io.github.osu87.chesspuzzles.data.settings.SettingsRepository
import io.github.osu87.chesspuzzles.ui.board.BoardThemes
import io.github.osu87.chesspuzzles.ui.board.PieceSetCatalog
import io.github.osu87.chesspuzzles.ui.theme.ChessPuzzlesTheme
import java.io.ByteArrayInputStream
import java.io.File
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The backup part of Settings: import asks first, says what it replaces, and explains a bad file. */
@RunWith(AndroidJUnit4::class)
class BackupSectionTest {

    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val databaseName = "backup-ui-test.db"
    private val folder = File(context.filesDir, "backup-ui-test")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var database: ProgressDatabase
    private lateinit var progress: ProgressRepository
    private lateinit var viewModel: BackupViewModel

    @Before
    fun open() {
        context.deleteDatabase(databaseName)
        folder.deleteRecursively()
        database = ProgressDatabase.open(context, databaseName)
        progress = ProgressRepository(database)
        val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(folder, "settings.preferences_pb") })
        val settings = SettingsRepository(store, BoardThemes.ids, PieceSetCatalog.SHIPPED_IDS.toSet())
        val backups = ProgressBackups(progress, settings, File(folder, "backups/before-import.json"), "0.7.0-test")
        viewModel = BackupViewModel(backups, scope)
        rule.setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            ChessPuzzlesTheme {
                BackupSectionContent(
                    state = state,
                    onExport = {},
                    onImport = {},
                    onPutBack = viewModel::loadSafetyCopy,
                    onConfirm = viewModel::confirmImport,
                    onCancel = viewModel::cancelImport,
                    onDismissMessage = viewModel::dismissMessage,
                )
            }
        }
    }

    @After
    fun close() {
        scope.cancel()
        database.close()
        context.deleteDatabase(databaseName)
        folder.deleteRecursively()
    }

    private fun attempt(id: String, at: Long) = PuzzleAttempt(
        puzzleId = id, completedAtEpochMs = at, tries = 1, result = PuzzleResult.WIN, hintUsed = false,
        solutionShown = false, origin = PuzzleOrigin.RATED, originTag = null, puzzleRating = 1600,
        puzzleRatingDeviation = 80, themes = listOf("fork"), openingTags = emptyList(),
        playerRatingAfter = 1612.0, playerDeviationAfter = 120.0, playerVolatilityAfter = 0.06,
    )

    private val file = ProgressExportFormat.encode(
        ProgressExport(
            exportedAtEpochMs = 1_796_000_000_000L,
            appVersion = "0.7.0",
            playerRating = PlayerRating(1612.0, 120.0, 0.06),
            attempts = listOf(attempt("aaaaa", 1_795_000_000_000L), attempt("bbbbb", 1_795_100_000_000L)),
        ),
    ).toByteArray()

    private fun load(bytes: ByteArray) = viewModel.load { ByteArrayInputStream(bytes) }

    private fun waitFor(tag: String) =
        rule.waitUntil(10_000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun importAsksFirstAndCancelChangesNothing() {
        load(file)
        waitFor(BackupTestTags.Question)
        rule.onNodeWithText("Replace your progress?").assertIsDisplayed()
        rule.onNodeWithText("The file has 2 puzzles and a rating of 1612", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Loading it replaces your current progress (rating 1500?, 0 puzzles) and your settings.").assertIsDisplayed()
        rule.onNodeWithText("A safety copy of your current progress is kept on this phone first", substring = true).assertIsDisplayed()
        rule.onNodeWithTag(BackupTestTags.Cancel).performClick()
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodesWithTag(BackupTestTags.Question).fetchSemanticsNodes().size)
        assertEquals(emptyList(), runBlocking { progress.allAttempts() })
    }

    @Test
    fun confirmingReplacesTheProgressAndOffersToPutTheOldBack() {
        load(file)
        waitFor(BackupTestTags.Question)
        rule.onNodeWithTag(BackupTestTags.Confirm).performClick()
        waitFor(BackupTestTags.Message)
        rule.onNodeWithText("Progress loaded").assertIsDisplayed()
        rule.onNodeWithText("Loaded 2 puzzles and a rating of 1612", substring = true).assertIsDisplayed()
        assertEquals(listOf("aaaaa", "bbbbb"), runBlocking { progress.allAttempts() }.map { it.puzzleId })
        rule.onNodeWithTag(BackupTestTags.MessageOk).performClick()
        rule.onNodeWithTag(BackupTestTags.PutBack).performClick()
        waitFor(BackupTestTags.Question)
        rule.onNodeWithText("Put back your earlier progress?").assertIsDisplayed()
        rule.onNodeWithText("The file has 0 puzzles and a rating of 1500?", substring = true).assertIsDisplayed()
    }

    @Test
    fun eachBadFileGetsItsOwnMessage() {
        val text = String(file, Charsets.UTF_8)
        val cases = listOf(
            """{"photo": true}""".toByteArray() to "This isn't a Chess Puzzles progress file. Your progress has not been changed.",
            text.replaceFirst("\"formatVersion\": 1", "\"formatVersion\": 2").toByteArray() to
                "This file was saved by a newer version of the app. Update the app, then load it again. Your progress has not been changed.",
            text.substring(0, text.length - 40).toByteArray() to "This file is damaged and can't be loaded",
        )
        for ((bytes, message) in cases) {
            load(bytes)
            waitFor(BackupTestTags.Message)
            rule.onNodeWithText("Couldn't load the file").assertIsDisplayed()
            rule.onNodeWithText(message, substring = true).assertIsDisplayed()
            rule.onNodeWithTag(BackupTestTags.MessageOk).performClick()
            rule.waitUntil(5_000) { rule.onAllNodesWithTag(BackupTestTags.Message).fetchSemanticsNodes().isEmpty() }
        }
        assertEquals(emptyList(), runBlocking { progress.allAttempts() })
    }
}

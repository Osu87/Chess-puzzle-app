package io.github.osu87.chesspuzzles

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.osu87.chesspuzzles.ui.home.HomeTestTags
import io.github.osu87.chesspuzzles.ui.puzzle.PuzzleTestTags
import io.github.osu87.chesspuzzles.ui.settings.SettingsTestTags
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.bhlangonijr.chesslib.Board
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Runs on an emulator or phone: `gradlew connectedDebugAndroidTest`. */
@RunWith(AndroidJUnit4::class)
class AppStartsTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun appOpensAndShowsItsName() {
        val appName = composeRule.activity.getString(R.string.app_name)

        composeRule.onNodeWithText(appName).assertIsDisplayed()
    }

    @Test
    fun playOpensAPuzzle() {
        composeRule.waitUntil(60_000) {
            composeRule.onAllNodesWithTag(HomeTestTags.Play).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag(HomeTestTags.Play).performClick()
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithTag(PuzzleTestTags.Status).fetchSemanticsNodes().any { node ->
                val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }.orEmpty()
                text.startsWith(composeRule.activity.getString(R.string.puzzle_your_turn, "").substringBefore(':'))
            }
        }
    }

    @Test
    fun settingsAreReachableFromHome() {
        // Home grows when the puzzles are ready (Play, themes, review), which moves Settings: wait for
        // that. Play only appears together with the rating and the review button (HomeScreen), so
        // once it is there nothing on Home moves any more.
        composeRule.waitUntil(60_000) {
            composeRule.onAllNodesWithTag(HomeTestTags.Play).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(HomeTestTags.Settings).performClick()
        composeRule.onNodeWithTag(SettingsTestTags.Coordinates).assertIsDisplayed()
        composeRule.onNodeWithTag(SettingsTestTags.Animations).assertIsDisplayed()
        // A debug build, so the board demo is there.
        composeRule.onNodeWithTag(SettingsTestTags.BoardDemo).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag(SettingsTestTags.About).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun theOnlyPermissionIsInternetAccess() {
        val context = composeRule.activity
        @Suppress("DEPRECATION")
        val info = context.packageManager.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_PERMISSIONS)
        // AndroidX adds a permission the app defines for itself (DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION),
        // which grants nothing outside the app: leave out the app's own.
        val requested = info.requestedPermissions.orEmpty().filterNot { it.startsWith(context.packageName + ".") }
        assertEquals(listOf(android.Manifest.permission.INTERNET), requested, "requested: $requested")
    }

    @Test
    fun chessRulesWorkOnAndroid() {
        val board = Board()
        assertEquals(20, board.legalMoves().size)

        // Fool's mate
        board.loadFromFen("rnb1kbnr/pppp1ppp/8/4p3/6Pq/5P2/PPPPP2P/RNBQKBNR w KQkq - 1 3")
        assertTrue(board.isMated)
    }
}

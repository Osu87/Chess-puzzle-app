package io.github.osu87.chesspuzzles

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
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
    fun chessRulesWorkOnAndroid() {
        val board = Board()
        assertEquals(20, board.legalMoves().size)

        // Fool's mate
        board.loadFromFen("rnb1kbnr/pppp1ppp/8/4p3/6Pq/5P2/PPPPP2P/RNBQKBNR w KQkq - 1 3")
        assertTrue(board.isMated)
    }
}

package io.github.osu87.chesspuzzles

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso.pressBack
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.osu87.chesspuzzles.core.model.Puzzle
import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin
import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import io.github.osu87.chesspuzzles.data.progress.DecidedResult
import io.github.osu87.chesspuzzles.ui.home.HomeTestTags
import io.github.osu87.chesspuzzles.ui.practice.PracticeTestTags
import io.github.osu87.chesspuzzles.ui.puzzle.PuzzleTestTags
import io.github.osu87.chesspuzzles.ui.review.ReviewTestTags
import io.github.osu87.chesspuzzles.ui.settings.SettingsTestTags
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The whole app on the emulator: practising a tag, and the "reviews off" setting. */
@RunWith(AndroidJUnit4::class)
class PracticeAndReviewTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val container get() = rule.activity.appContainer

    private fun string(id: Int, vararg args: Any) = rule.activity.getString(id, *args)

    private fun waitForTag(tag: String, timeout: Long = 30_000) =
        rule.waitUntil(timeout) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForNoTag(tag: String) =
        rule.waitUntil(10_000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty() }

    private fun setReviews(on: Boolean) = runBlocking { container.settings.setReviewsEnabled(on) }

    /** Records a failed rated puzzle, as if the player had just lost it. */
    private fun fail(puzzle: Puzzle) = runBlocking {
        container.progress.recordResult(
            DecidedResult(puzzle, PuzzleResult.LOSS, 1, false, true, PuzzleOrigin.RATED, null, System.currentTimeMillis()),
        )
    }

    private fun unseenPuzzle(): Puzzle = runBlocking {
        val db = container.puzzleDatabase.database()
        val seen = container.progress.seenPuzzleIds()
        db.randomIds(1400..1600, null, 50).first { it !in seen }.let { db.puzzle(it)!! }
    }

    @After
    fun reviewsBackOn() = setReviews(true)

    @Test
    fun practisingANajdorfShowsWhatIsPractisedAndOnlyGivesNajdorfs() {
        waitForTag(HomeTestTags.Practice)
        rule.onNodeWithTag(HomeTestTags.Practice).performClick()
        waitForTag(PracticeTestTags.List)
        rule.onNodeWithTag(PracticeTestTags.Search).performTextInput("najdorf")
        val tag = "Sicilian_Defense_Najdorf_Variation"
        val row = PracticeTestTags.row("hit:opening:$tag")
        waitForTag(row)
        rule.onNodeWithTag(row).performClick()
        waitForTag(PuzzleTestTags.Mode)
        rule.onNodeWithTag(PuzzleTestTags.Mode)
            .assert(hasText(string(R.string.puzzle_mode_practice, "Sicilian Defense: Najdorf Variation")))
        rule.onNodeWithTag(PuzzleTestTags.Mode).assertIsDisplayed()
    }

    @Test
    fun withReviewsOffNoReviewAppearsAndTurningThemOnShowsWhatWasFailedMeanwhile() {
        setReviews(true)
        val before = unseenPuzzle()
        fail(before)
        waitForTag(HomeTestTags.Review)

        // Off: the review button goes, nothing on Home mentions reviews, and no review puzzle is given.
        setReviews(false)
        waitForNoTag(HomeTestTags.Review)
        val reviewWord = string(R.string.home_review)
        assertTrue(rule.onAllNodesWithText(reviewWord, substring = true).fetchSemanticsNodes().isEmpty())
        assertNull(runBlocking { container.reviewSupplier(null).next() })
        assertNull(runBlocking { container.reviewSupplier(before.id).next() })

        // Failing a puzzle while off is still recorded, but shows nowhere.
        val meanwhile = unseenPuzzle()
        fail(meanwhile)
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithTag(HomeTestTags.Review).fetchSemanticsNodes().isEmpty())

        // A rated puzzle shows no review label either.
        rule.onNodeWithTag(HomeTestTags.Play).performClick()
        waitForTag(PuzzleTestTags.Status)
        assertTrue(rule.onAllNodesWithTag(PuzzleTestTags.Mode).fetchSemanticsNodes().isEmpty())
        pressBack()

        // The setting itself is on the Settings screen; switch it back on there.
        waitForTag(HomeTestTags.Settings)
        rule.onNodeWithTag(HomeTestTags.Settings).performClick()
        waitForTag(SettingsTestTags.Reviews)
        rule.onNodeWithTag(SettingsTestTags.Reviews).performScrollTo().performClick()
        rule.waitUntil(10_000) { runBlocking { container.settings.settings.first().reviewsEnabled } }
        pressBack()

        // Back on: both failures are there, the one from while it was off included.
        waitForTag(HomeTestTags.Review)
        rule.onNodeWithTag(HomeTestTags.Review).performClick()
        waitForTag(ReviewTestTags.List)
        for (puzzle in listOf(before, meanwhile)) {
            // The list is oldest first, so with a long history these two are far down: scroll to them.
            rule.waitUntil(10_000) {
                runCatching {
                    rule.onNodeWithTag(ReviewTestTags.List).performScrollToNode(hasTestTag(ReviewTestTags.entry(puzzle.id)))
                }.isSuccess
            }
            rule.waitUntil(10_000) {
                rule.onAllNodes(hasTestTag(ReviewTestTags.entry(puzzle.id)), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
        }
        assertTrue(runBlocking { container.reviewSupplier(before.id).next() }!!.id == before.id)
    }
}

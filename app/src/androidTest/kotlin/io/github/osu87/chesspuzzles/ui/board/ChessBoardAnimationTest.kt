package io.github.osu87.chesspuzzles.ui.board

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Which changes slide and which show at once. The tests stop the clock, step it by hand, and
 * compare what is on screen part-way with what is there at the end. Runs on an emulator or phone.
 */
@RunWith(AndroidJUnit4::class)
class ChessBoardAnimationTest {

    @get:Rule
    val rule = createComposeRule()

    private val harness by lazy { BoardHarness(rule, BoardPosition.Start) }

    private val afterE4 = BoardPosition.fromFen("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR")

    /** From here on time passes only when the test says so. Everything asked for so far is finished first. */
    private fun stopClock() {
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
    }

    /** Lets the board take in a change, then stops part-way through a slide. */
    private fun stepIntoSlide() {
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeBy(PART_WAY_MILLIS)
    }

    private fun finishSlide() {
        rule.mainClock.advanceTimeBy(LONG_ENOUGH_MILLIS)
    }

    private fun showFromOutside(position: BoardPosition) {
        rule.runOnUiThread { harness.position = position }
    }

    @Test
    fun aMoveFromOutsideSlides() {
        harness.show()
        val before = harness.picture()
        stopClock()

        showFromOutside(afterE4)
        stepIntoSlide()
        val partWay = harness.picture()
        finishSlide()
        val after = harness.picture()

        assertFalse(after.sameAs(before))
        assertFalse(partWay.sameAs(before), "Nothing had moved part-way")
        assertFalse(partWay.sameAs(after), "The piece was already there part-way")
        // The pawn is somewhere between e2 and e4, and nothing else has changed.
        val cell = after.width / 8
        assertTrue(partWay.differences(after).all { (x, y) -> x / cell == 4 && y / cell in 4..6 })
        assertEquals("e4, white pawn", harness.describe("e4"))
    }

    @Test
    fun withAnimationsOffAMoveFromOutsideShowsAtOnce() {
        harness.animate = false
        harness.show()
        val before = harness.picture()
        stopClock()

        showFromOutside(afterE4)
        rule.mainClock.advanceTimeByFrame()
        val atOnce = harness.picture()
        finishSlide()
        val after = harness.picture()

        assertFalse(after.sameAs(before))
        assertTrue(atOnce.sameAs(after))
    }

    @Test
    fun aMoveMadeByDraggingIsNotPlayedAgain() {
        harness.show()
        val before = harness.picture()
        stopClock()

        harness.drag("g1", "f3")
        stepIntoSlide()
        val partWay = harness.picture()
        finishSlide()
        val after = harness.picture()

        assertEquals(listOf("g1f3"), harness.moves.map { it.uci })
        assertFalse(after.sameAs(before))
        assertTrue(partWay.sameAs(after), "The dragged piece moved again after it was dropped")
        assertEquals("f3, white knight", harness.describe("f3"))
    }

    @Test
    fun aMoveMadeByTappingSlides() {
        harness.show()
        stopClock()

        harness.tap("g1")
        rule.mainClock.advanceTimeByFrame()
        harness.tap("f3")
        stepIntoSlide()
        val partWay = harness.picture()
        finishSlide()
        val after = harness.picture()

        assertEquals(listOf("g1f3"), harness.moves.map { it.uci })
        assertFalse(partWay.sameAs(after), "The tapped piece was already there part-way")
        assertEquals("f3, white knight", harness.describe("f3"))
    }

    @Test
    fun anIllegalDragSlidesBack() {
        harness.show()
        val before = harness.picture()
        stopClock()

        harness.drag("e2", "e6")
        stepIntoSlide()
        val partWay = harness.picture()
        finishSlide()
        val after = harness.picture()

        assertTrue(harness.moves.isEmpty())
        assertFalse(partWay.sameAs(before), "The piece was back at once")
        assertTrue(after.sameAs(before))
    }

    @Test
    fun withAnimationsOffAnIllegalDragIsBackAtOnce() {
        harness.animate = false
        harness.show()
        val before = harness.picture()
        stopClock()

        harness.drag("e2", "e6")
        rule.mainClock.advanceTimeByFrame()

        assertTrue(harness.picture().sameAs(before))
    }

    @Test
    fun aCancelledPromotionSlidesThePawnBack() {
        val harness = BoardHarness(rule, BoardPosition.fromFen("4k3/P7/8/8/8/8/8/4K3"))
        harness.show()
        val before = harness.picture()

        harness.tap("a7")
        harness.tap("a8")
        stopClock()
        // A tap on the dimmed board, away from the four pieces.
        harness.tap("e3")
        rule.mainClock.advanceTimeByFrame()
        rule.mainClock.advanceTimeBy(PART_WAY_MILLIS)
        val partWay = harness.picture()
        rule.mainClock.advanceTimeBy(LONG_ENOUGH_MILLIS)
        val after = harness.picture()

        assertTrue(harness.moves.isEmpty())
        assertFalse(partWay.sameAs(before), "The pawn was back at once")
        assertTrue(after.sameAs(before))
    }

    @Test
    fun castlingFromOutsideSlidesTheKingAndTheRook() {
        val harness = BoardHarness(rule, BoardPosition.fromFen("4k3/8/8/8/8/8/8/4K2R"))
        harness.show()
        stopClock()

        rule.runOnUiThread { harness.position = BoardPosition.fromFen("4k3/8/8/8/8/8/8/5RK1") }
        stepIntoSlide()
        val partWay = harness.picture()
        finishSlide()
        val after = harness.picture()

        // Part-way, the king is not yet on g1 and the rook not yet on f1.
        val cell = after.width / 8
        val unfinished = partWay.differences(after)
        assertTrue(unfinished.any { (x, y) -> x / cell == 6 && y / cell == 7 }, "The king was on g1 at once")
        assertTrue(unfinished.any { (x, y) -> x / cell == 5 && y / cell == 7 }, "The rook was on f1 at once")
        assertTrue(unfinished.all { (_, y) -> y / cell == 7 })
        assertEquals("g1, white king", harness.describe("g1"))
        assertEquals("f1, white rook", harness.describe("f1"))
    }

    @Test
    fun aPromotionFromOutsideSlidesThePawnAndEndsWithTheNewPiece() {
        val harness = BoardHarness(rule, BoardPosition.fromFen("4k3/P7/8/8/8/8/8/4K3"))
        harness.show()
        val before = harness.picture()
        stopClock()

        rule.runOnUiThread { harness.position = BoardPosition.fromFen("Q3k3/8/8/8/8/8/8/4K3") }
        stepIntoSlide()
        val partWay = harness.picture()
        finishSlide()
        val after = harness.picture()

        assertFalse(partWay.sameAs(before))
        assertFalse(partWay.sameAs(after))
        assertEquals("a8, white queen", harness.describe("a8"))

        // Shown without animation, the same position looks the same: the queen is what is left.
        rule.mainClock.autoAdvance = true
        harness.change {
            animate = false
            position = BoardPosition.Empty
        }
        harness.change { position = BoardPosition.fromFen("Q3k3/8/8/8/8/8/8/4K3") }
        assertTrue(harness.picture().sameAs(after))
    }

    @Test
    fun aSecondChangeDuringASlideEndsOnTheLastPosition() {
        harness.show()
        stopClock()

        showFromOutside(afterE4)
        stepIntoSlide()
        val afterE4E5 = BoardPosition.fromFen("rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR")
        showFromOutside(afterE4E5)
        stepIntoSlide()
        finishSlide()
        val after = harness.picture()

        rule.mainClock.autoAdvance = true
        harness.change {
            animate = false
            position = BoardPosition.Empty
        }
        harness.change { position = afterE4E5 }
        assertTrue(harness.picture().sameAs(after))
    }

    private companion object {
        /** Less than the time a slide takes. */
        const val PART_WAY_MILLIS = 96L

        /** More than the time a slide takes. */
        const val LONG_ENOUGH_MILLIS = 600L
    }
}

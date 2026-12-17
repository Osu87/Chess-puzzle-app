package io.github.osu87.chesspuzzles.ui.board

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The set of arrows and the gesture that draws them, without Compose. */
class BoardArrowsTest {

    private val e2 = Square("e2")
    private val e4 = Square("e4")
    private val g1 = Square("g1")
    private val f3 = Square("f3")
    private val d8 = Square("d8")

    // --- The set ---

    @Test
    fun `an arrow is added, kept in order, and drawing it again takes it away`() {
        val one = BoardArrows.None.toggle(BoardArrow(e2, e4))
        val two = one.toggle(BoardArrow(g1, f3))
        assertEquals(listOf("e2e4", "g1f3"), two.arrows.map { it.toString() })
        assertEquals(2, two.size)
        assertTrue(BoardArrow(e2, e4) in two)

        val back = two.toggle(BoardArrow(e2, e4))
        assertEquals(listOf(BoardArrow(g1, f3)), back.arrows)
        assertTrue(back.toggle(BoardArrow(g1, f3)).isEmpty())
    }

    @Test
    fun `an arrow and its reverse are different arrows`() {
        val both = BoardArrows.None.toggle(BoardArrow(e2, e4)).toggle(BoardArrow(e4, e2))
        assertEquals(2, both.size)
    }

    @Test
    fun `an arrow needs two different squares`() {
        assertFailsWith<IllegalArgumentException> { BoardArrow(e2, e2) }
    }

    // --- The gesture ---

    private fun gestures(start: ArrowStart?) = ArrowGestures(start)

    /** A tap that goes down at [at] and comes up 50 ms later. */
    private fun ArrowGestures.tap(square: Square, at: Long, hasPiece: Boolean = true) =
        tapped(square, hasPiece, downMillis = at, upMillis = at + 50, doubleTapMillis = DOUBLE_TAP)

    @Test
    fun `a hold arms with hold and both, not with double tap`() {
        for (start in listOf(ArrowStart.Hold, ArrowStart.Both)) {
            val g = gestures(start)
            assertTrue(g.watchesHold(hasPiece = true))
            assertTrue(g.held(e2, hasPiece = true), "$start")
            assertEquals(ArrowPhase.Armed(e2), g.phase)
        }
        val g = gestures(ArrowStart.DoubleTap)
        assertFalse(g.watchesHold(hasPiece = true))
        assertFalse(g.held(e2, hasPiece = true))
        assertEquals(ArrowPhase.Idle, g.phase)
    }

    @Test
    fun `a double tap arms with double tap and both, not with hold`() {
        for (start in listOf(ArrowStart.DoubleTap, ArrowStart.Both)) {
            val g = gestures(start)
            assertFalse(g.tap(e2, at = 1_000), "the first tap is an ordinary tap")
            assertTrue(g.tap(e2, at = 1_200), "$start")
            assertEquals(e2, g.armedFrom)
        }
        val g = gestures(ArrowStart.Hold)
        assertFalse(g.tap(e2, at = 1_000))
        assertFalse(g.tap(e2, at = 1_200), "with hold only, the second tap is an ordinary tap")
        assertEquals(ArrowPhase.Idle, g.phase)
    }

    @Test
    fun `a double tap needs the same square, a piece, and the second tap in time`() {
        val g = gestures(ArrowStart.Both)
        assertFalse(g.tap(e2, at = 1_000))
        assertFalse(g.tap(e4, at = 1_100), "another square")
        assertFalse(g.tap(e2, at = 1_200))
        // Goes down 350 ms after the first came up (at 1250): too late.
        assertFalse(g.tap(e2, at = 1_250 + DOUBLE_TAP + 1))
        assertFalse(g.isArmed)

        val empty = gestures(ArrowStart.Both)
        assertFalse(empty.tap(e4, at = 0, hasPiece = false))
        assertFalse(empty.tap(e4, at = 100, hasPiece = false), "no arrow starts on an empty square")
        assertFalse(empty.watchesHold(hasPiece = false))
        assertFalse(empty.held(e4, hasPiece = false))
    }

    @Test
    fun `a drag between two taps means they are not a double tap`() {
        val g = gestures(ArrowStart.Both)
        g.tap(e2, at = 1_000)
        g.notATap()
        assertFalse(g.tap(e2, at = 1_100))
    }

    @Test
    fun `three quick taps arm on the second, and the third goes to the arrow`() {
        val g = gestures(ArrowStart.Both)
        g.tap(e2, at = 0)
        assertTrue(g.tap(e2, at = 100))
        // The board sends the next touch to release, never to tapped, while armed.
        assertFalse(g.tap(e2, at = 200))
        assertTrue(g.isArmed)
    }

    @Test
    fun `once armed a tap on another square draws the arrow and ends arrow drawing`() {
        val g = gestures(ArrowStart.Both)
        g.held(g1, hasPiece = true)
        assertEquals(BoardArrow(g1, f3), g.release(f3, armingTouch = false))
        assertEquals(ArrowPhase.Idle, g.phase)
    }

    @Test
    fun `the hold may go on as a drag that follows the finger`() {
        val g = gestures(ArrowStart.Hold)
        g.held(g1, hasPiece = true)
        g.pointAt(g1)
        g.pointAt(f3)
        assertEquals(ArrowPhase.Armed(g1, f3), g.phase)
        g.pointAt(null)
        assertEquals(ArrowPhase.Armed(g1, null), g.phase)
        g.pointAt(d8)
        assertEquals(BoardArrow(g1, d8), g.release(d8, armingTouch = true))
        assertFalse(g.isArmed)
    }

    @Test
    fun `lifting the hold on its own square leaves arrow drawing armed`() {
        val g = gestures(ArrowStart.Hold)
        g.held(e2, hasPiece = true)
        assertNull(g.release(e2, armingTouch = true))
        assertEquals(ArrowPhase.Armed(e2), g.phase)
        assertEquals(BoardArrow(e2, e4), g.release(e4, armingTouch = false))
    }

    @Test
    fun `tapping the piece again, or letting go off the board, backs out`() {
        val g = gestures(ArrowStart.Both)
        g.held(e2, hasPiece = true)
        assertNull(g.release(e2, armingTouch = true))
        assertNull(g.release(e2, armingTouch = false))
        assertEquals(ArrowPhase.Idle, g.phase)

        g.held(e2, hasPiece = true)
        assertNull(g.release(null, armingTouch = true))
        assertEquals(ArrowPhase.Idle, g.phase)
    }

    @Test
    fun `while armed no new hold or double tap starts`() {
        val g = gestures(ArrowStart.Both)
        g.held(e2, hasPiece = true)
        assertFalse(g.watchesHold(hasPiece = true))
        assertFalse(g.held(g1, hasPiece = true))
        assertEquals(e2, g.armedFrom)
    }

    @Test
    fun `reset backs out and forgets the last tap`() {
        val g = gestures(ArrowStart.Both)
        g.held(e2, hasPiece = true)
        g.reset()
        assertEquals(ArrowPhase.Idle, g.phase)

        g.tap(e2, at = 0)
        g.reset()
        assertFalse(g.tap(e2, at = 100), "a tap before the position changed does not count")
    }

    @Test
    fun `a board without arrows never arms, and turning arrows off backs out`() {
        val none = gestures(null)
        assertFalse(none.watchesHold(hasPiece = true))
        assertFalse(none.held(e2, hasPiece = true))
        none.tap(e2, at = 0)
        assertFalse(none.tap(e2, at = 100))
        assertNull(none.release(e4, armingTouch = false))

        val g = gestures(ArrowStart.Both)
        g.held(e2, hasPiece = true)
        g.start = null
        assertEquals(ArrowPhase.Idle, g.phase)
    }

    @Test
    fun `the setting can change between gestures`() {
        val g = gestures(ArrowStart.Hold)
        g.tap(e2, at = 0)
        assertFalse(g.tap(e2, at = 100))
        g.start = ArrowStart.DoubleTap
        assertFalse(g.held(e2, hasPiece = true))
        g.tap(e2, at = 1_000)
        assertTrue(g.tap(e2, at = 1_100))
    }

    private companion object {
        const val DOUBLE_TAP = 300L
    }
}

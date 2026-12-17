package io.github.osu87.chesspuzzles.ui.board

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A board on its own for a test, with a caller that behaves as the puzzle screen will: it holds
 * the position, says where pieces may go by [TestRules], and answers every move by showing it.
 */
internal class BoardHarness(private val rule: ComposeContentTestRule, start: BoardPosition) {

    var position by mutableStateOf(start)
    var bottomSide by mutableStateOf(PieceColor.White)
    var movableSide: PieceColor? by mutableStateOf(PieceColor.White)
    var highlights by mutableStateOf(BoardHighlights.None)
    var showCoordinates by mutableStateOf(true)
    var animate by mutableStateOf(true)

    /** Null: no arrows, as on every board before arrows were added. */
    var arrowStart: ArrowStart? by mutableStateOf(null)

    /** How often the board has said that arrow drawing started. */
    var arrowStarts = 0

    /**
     * The system's own pieces unless a test says otherwise: they are there from the first frame,
     * while an SVG set arrives a little later, which a test comparing pictures would have to wait for.
     */
    var pieceSet: PieceSet by mutableStateOf(GlyphPieceSet)

    /** Every move the board has reported. */
    val moves = ArrayList<BoardMove>()

    /** How often the board has asked whether a move is a promotion. */
    var promotionQuestions = 0

    fun show(width: Dp = 320.dp, height: Dp = 320.dp) {
        rule.setContent { Content(width, height) }
    }

    @Composable
    private fun Content(width: Dp, height: Dp) {
        Box(Modifier.size(width, height)) {
            ChessBoard(
                position = position,
                bottomSide = bottomSide,
                movableSide = movableSide,
                legalDestinations = { from -> TestRules.destinations(position, from) },
                isPromotion = { from, to ->
                    promotionQuestions++
                    TestRules.isPromotion(position, from, to)
                },
                onMove = { move ->
                    moves += move
                    position = TestRules.play(position, move)
                },
                highlights = highlights,
                showCoordinates = showCoordinates,
                animate = animate,
                pieceSet = pieceSet,
                arrowStart = arrowStart,
                onArrowStart = { arrowStarts++ },
            )
        }
    }

    /** Changes what the caller passes to the board, on the UI thread as a real caller would. */
    fun change(block: BoardHarness.() -> Unit) {
        rule.runOnUiThread { block() }
        rule.waitForIdle()
    }

    /** The moves reported so far, in UCI, once the board has settled. */
    fun reported(): List<String> = rule.runOnIdle { moves.map { it.uci } }

    val board: SemanticsNodeInteraction get() = rule.onNodeWithTag(BoardTestTags.Board)

    fun square(name: String): SemanticsNodeInteraction = rule.onNodeWithTag(BoardTestTags.square(Square(name)))

    fun tap(name: String) {
        square(name).performClick()
    }

    /** What the square's content description says, such as "e4, white knight". */
    fun describe(name: String): String =
        square(name).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)!!.single()

    /** The middle of a square, measured from the board's top-left corner. */
    fun center(name: String): Offset = bounds(name).center - boardBounds().topLeft

    fun bounds(name: String): Rect = square(name).fetchSemanticsNode().boundsInRoot

    fun boardBounds(): Rect = board.fetchSemanticsNode().boundsInRoot

    /** Puts a finger down on [from] and moves it to [to] in small steps, without lifting it. */
    fun startDrag(from: String, to: String) = startDrag(from, center(to))

    /** Puts a finger down on [from] and moves it to [end], measured from the board's top-left corner. */
    fun startDrag(from: String, end: Offset) {
        val start = center(from)
        board.performTouchInput {
            down(start)
            for (step in 1..DRAG_STEPS) moveTo(lerp(start, end, step / DRAG_STEPS.toFloat()))
        }
    }

    /** Lifts the finger put down by [startDrag]. */
    fun endDrag() {
        board.performTouchInput { up() }
    }

    fun drag(from: String, to: String) {
        startDrag(from, to)
        endDrag()
    }

    /** A real tap on the square, through the board's touch handling (not the square's click action). */
    fun touchTap(name: String) {
        val at = center(name)
        board.performTouchInput { click(at) }
    }

    /** Two taps on the square within the double-tap time. */
    fun doubleTap(name: String) {
        val at = center(name)
        board.performTouchInput { doubleClick(at) }
    }

    /** Two taps on the square a second apart: not a double tap. */
    fun twoSlowTaps(name: String) {
        val at = center(name)
        board.performTouchInput {
            click(at)
            advanceEventTime(1_000)
            click(at)
        }
    }

    /** A finger held still on the square for longer than the long-press time, then lifted. */
    fun hold(name: String) {
        val at = center(name)
        board.performTouchInput { longClick(at) }
    }

    /** A finger held still on [from] for longer than the long-press time, then dragged to [to] and lifted. */
    fun holdAndDrag(from: String, to: String, lift: Boolean = true) {
        val start = center(from)
        val end = center(to)
        board.performTouchInput {
            down(start)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            for (step in 1..DRAG_STEPS) moveTo(lerp(start, end, step / DRAG_STEPS.toFloat()))
            if (lift) up()
        }
    }

    /** The arrows on the board, oldest first, as "e2e4". */
    fun arrows(): List<String> =
        rule.onNodeWithTag(BoardTestTags.Arrows).fetchSemanticsNode().config.getOrNull(BoardSemantics.Arrows)!!

    /** The square an arrow is being started from, or null. */
    fun arrowFrom(): String? =
        rule.onNodeWithTag(BoardTestTags.Arrows).fetchSemanticsNode().config.getOrNull(BoardSemantics.ArrowFrom)

    /** The board's pixels as they are on screen now. */
    fun picture(): Picture {
        val bitmap = board.captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return Picture(bitmap.width, bitmap.height, pixels)
    }

    private companion object {
        const val DRAG_STEPS = 8
    }
}

/** A screenshot of the board, to compare with another. */
internal class Picture(val width: Int, val height: Int, private val pixels: IntArray) {

    fun sameAs(other: Picture): Boolean = differences(other).isEmpty()

    /** The places where the two pictures differ, as (x, y). */
    fun differences(other: Picture): List<Pair<Int, Int>> {
        require(width == other.width && height == other.height) { "The pictures are not the same size" }
        val result = ArrayList<Pair<Int, Int>>()
        for (index in pixels.indices) {
            if (pixels[index] != other.pixels[index]) result += (index % width) to (index / width)
        }
        return result
    }
}

/**
 * Stand-in rules, just enough for the tests: pawns step forward (two squares from their own
 * second rank) and capture diagonally, knights jump, kings step one square. Nothing else moves.
 * A pawn reaching the far rank promotes.
 */
internal object TestRules {

    fun destinations(position: BoardPosition, from: Square): Set<Square> {
        val piece = position[from] ?: return emptySet()
        val result = HashSet<Square>()

        fun offset(files: Int, ranks: Int): Square? {
            val file = from.file + files
            val rank = from.rank + ranks
            return if (file in 0..7 && rank in 0..7) Square(file, rank) else null
        }

        when (piece.type) {
            PieceType.Pawn -> {
                val forward = if (piece.color == PieceColor.White) 1 else -1
                val homeRank = if (piece.color == PieceColor.White) 1 else 6
                val one = offset(0, forward)
                if (one != null && position[one] == null) {
                    result += one
                    val two = offset(0, 2 * forward)
                    if (from.rank == homeRank && two != null && position[two] == null) result += two
                }
                for (side in intArrayOf(-1, 1)) {
                    val to = offset(side, forward) ?: continue
                    if (position[to]?.color == piece.color.opposite) result += to
                }
            }

            PieceType.Knight, PieceType.King -> {
                val steps = if (piece.type == PieceType.Knight) KnightJumps else KingSteps
                for ((files, ranks) in steps) {
                    val to = offset(files, ranks) ?: continue
                    if (position[to]?.color != piece.color) result += to
                }
            }

            else -> Unit
        }
        return result
    }

    fun isPromotion(position: BoardPosition, from: Square, to: Square): Boolean =
        position[from]?.type == PieceType.Pawn && (to.rank == 0 || to.rank == 7)

    fun play(position: BoardPosition, move: BoardMove): BoardPosition {
        val piece = position[move.from] ?: return position
        val arrives = move.promotion?.let { Piece(piece.color, it) } ?: piece
        return BoardPosition(position.pieces - move.from + (move.to to arrives))
    }

    private val KnightJumps = listOf(1 to 2, 2 to 1, 2 to -1, 1 to -2, -1 to -2, -2 to -1, -2 to 1, -1 to 2)
    private val KingSteps = listOf(1 to 0, 1 to 1, 0 to 1, -1 to 1, -1 to 0, -1 to -1, 0 to -1, 1 to -1)
}

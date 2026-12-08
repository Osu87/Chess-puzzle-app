package io.github.osu87.chesspuzzles.ui.board

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * The board's colours. The highlight colours are painted over the squares, so give them some
 * transparency; the marks for a wrong and a correct move also use theirs, made solid, for the badge
 * in the square's corner. The coordinates are written in the colour of the opposite square.
 */
@Immutable
data class BoardTheme(
    val lightSquare: Color,
    val darkSquare: Color,
    /** Both squares of the last move. */
    val lastMove: Color,
    /** The square of the piece the user has picked up or tapped. */
    val selected: Color,
    /** The dots and rings on the squares the selected piece can go to. */
    val destination: Color,
    /** The mark around the square under the finger during a drag. */
    val dragTarget: Color,
    /** The glow behind a king in check. */
    val check: Color,
    val hint: Color,
    val wrongMove: Color,
    val correctMove: Color,
) {
    companion object {

        /** The default: a brown board. */
        val Brown = BoardTheme(
            lightSquare = Color(0xFFF0D9B5),
            darkSquare = Color(0xFFB58863),
            lastMove = Color(0x6E9BC700),
            selected = Color(0x8014551E),
            destination = Color(0x7014551E),
            dragTarget = Color(0x38000000),
            check = Color(0xFFE00000),
            hint = Color(0xA61E88E5),
            wrongMove = Color(0xB3D32F2F),
            correctMove = Color(0xB34C9A2A),
        )
    }
}

/**
 * What to point out on the board. Everything is optional. The selected square and the squares the
 * selected piece can go to are not here: the board shows those itself.
 */
@Immutable
data class BoardHighlights(
    /** The move just played: both its squares are tinted. Only [BoardMove.from] and [BoardMove.to] are used. */
    val lastMove: BoardMove? = null,
    /** The square of a king that is in check. */
    val check: Square? = null,
    /** A square to draw the eye to: for a hint, the piece to move. */
    val hint: Square? = null,
    /** Marks a wrong move: the square the piece went to gets a red tint and a cross. */
    val wrongMove: Square? = null,
    /** Marks a correct move: the square the piece went to gets a green tint and a tick. */
    val correctMove: Square? = null,
) {
    companion object {

        /** Nothing highlighted. */
        val None = BoardHighlights()
    }
}

/** The test tags the board puts on its parts, for UI tests. */
object BoardTestTags {

    /** The board itself. */
    const val Board = "chess-board"

    /**
     * One square. Its content description says what is on it: "e4, white knight" or "e4, empty".
     * The selected square is marked selected, and a square the selected piece can go to has the
     * state description "legal move".
     */
    fun square(square: Square): String = "square-${square.name}"

    /** One of the four pieces in the promotion chooser, such as "promotion-queen". */
    fun promotion(type: PieceType): String = "promotion-${type.name.lowercase()}"

    /** The dimmed board behind the promotion chooser. Tapping it cancels the promotion. */
    const val PromotionCancel = "promotion-cancel"
}

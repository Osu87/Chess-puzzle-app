package io.github.osu87.chesspuzzles.ui.board

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt

/*
 * The 64 squares as far as a screen reader or a UI test can tell: each is an invisible box with a
 * name, a description of what stands on it, and a click that does what a tap does. Nothing is
 * drawn here and no touches are read, so the boxes cost nothing while a piece is dragged; they are
 * recomposed only when the position or the selection changes.
 */

@Composable
internal fun SquareGrid(state: ChessBoardState, modifier: Modifier) {
    val shown = state.shown
    val selected = state.selected
    val destinations = state.destinations
    val clickable = state.movableSide != null
    val bottomSide = state.bottomSide
    Layout(
        content = {
            for (index in 0 until 64) {
                val square = Square(index)
                SquareBox(state, square, shown[square], square == selected, square in destinations, clickable)
            }
        },
        modifier = modifier,
        measurePolicy = remember(bottomSide) { squareGridPolicy(bottomSide) },
    )
}

/** Lays the 64 boxes, given in order of [Square.index], out as the board is drawn. */
private fun squareGridPolicy(bottomSide: PieceColor) = MeasurePolicy { measurables, constraints ->
    val side = minOf(constraints.maxWidth, constraints.maxHeight)
    fun edge(index: Int) = cellEdge(index, side.toFloat()).roundToInt()
    val placeables = measurables.mapIndexed { index, measurable ->
        val square = Square(index)
        val column = square.column(bottomSide)
        val row = square.row(bottomSide)
        measurable.measure(Constraints.fixed(edge(column + 1) - edge(column), edge(row + 1) - edge(row)))
    }
    layout(side, side) {
        placeables.forEachIndexed { index, placeable ->
            val square = Square(index)
            // Not mirrored for right-to-left languages: the a-file stays where the board puts it.
            placeable.place(edge(square.column(bottomSide)), edge(square.row(bottomSide)))
        }
    }
}

@Composable
private fun SquareBox(
    state: ChessBoardState,
    square: Square,
    piece: Piece?,
    selected: Boolean,
    destination: Boolean,
    clickable: Boolean,
) {
    Box(
        Modifier
            .testTag(BoardTestTags.square(square))
            .semantics {
                contentDescription = describeSquare(square, piece)
                if (selected) this.selected = true
                if (destination) stateDescription = LEGAL_MOVE
                if (clickable) {
                    onClick {
                        state.onTap(square)
                        true
                    }
                }
            },
    )
}

/** What a screen reader says for a square: "e4, white knight", or "e4, empty". */
internal fun describeSquare(square: Square, piece: Piece?): String =
    if (piece == null) "${square.name}, empty" else "${square.name}, ${describePiece(piece)}"

/** A piece in words: "white knight". */
internal fun describePiece(piece: Piece): String = "${piece.color.name.lowercase()} ${piece.type.name.lowercase()}"

private const val LEGAL_MOVE = "legal move"

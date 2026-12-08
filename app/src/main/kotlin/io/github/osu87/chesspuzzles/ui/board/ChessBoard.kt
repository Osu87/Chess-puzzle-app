package io.github.osu87.chesspuzzles.ui.board

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.zIndex

/**
 * A chessboard the user can move pieces on, by tapping or by dragging. It is square: it takes the
 * full width it is given, or the full height if that is less.
 *
 * The board knows no chess rules. It draws [position], asks the caller where a piece may go, and
 * reports the move the user makes. It never changes the position itself: the caller answers
 * [onMove] by passing a new [position].
 *
 * **Moving.** Tapping one of the [movableSide]'s pieces selects it and shows [legalDestinations]
 * for its square; tapping one of those squares moves it. Or the piece is dragged: it follows the
 * finger, and goes to the square under the finger when let go. A tap or a drop on any other square
 * is refused without telling the caller, and a dragged piece slides back.
 *
 * **After a move.** The board shows the piece on its new square at once and calls [onMove]. It
 * then takes no more moves until [position] changes, so every move must be answered with a new
 * position, even one that is to be taken back: pass the position with the move made, then the
 * earlier one again.
 *
 * **Promotion.** If [isPromotion] says yes for a move, the board first shows a choice of queen,
 * knight, rook and bishop over the promotion square. [onMove] then gets the move with
 * [BoardMove.promotion] set. Tapping anywhere else cancels: the pawn goes back and [onMove] is not
 * called.
 *
 * **Animation.** Whenever [position] changes, the board compares it with what it was showing and
 * slides each piece that moved to its new square: the rook too in castling, the pawn that turns
 * into another piece in a promotion. Captured pieces fade out. A move the user has just made is
 * already on the board, so it is not played again. The board cannot tell a move from a new
 * puzzle: to show an unrelated position with no animation, wrap the board in `key(puzzleId) { }`.
 *
 * @param position the pieces to show
 * @param bottomSide the side at the bottom of the board: [PieceColor.Black] turns the board round
 * @param movableSide the side whose pieces the user may move, or null to lock the board (while it
 *   is not the user's turn, or a reply is being played)
 * @param legalDestinations the squares the piece on the given square may move to. Called when the
 *   user selects or picks up a piece
 * @param isPromotion whether moving from the first square to the second is a pawn promotion.
 *   Called for a move that [legalDestinations] allows, before [onMove]
 * @param onMove the move the user made: always one that [legalDestinations] allows
 * @param highlights the last move, a king in check, a hint, and the mark for a wrong or correct move
 * @param showLegalDestinations whether to mark the squares the selected piece can go to: a dot,
 *   or a ring around a piece that can be captured
 * @param showCoordinates whether to write the file letters and rank numbers along the edges
 * @param animate whether pieces slide. If false, every change shows at once
 * @param pieceSet the piece pictures: an [SvgPieceSet], or [GlyphPieceSet] which needs no files
 * @param theme the board's squares, coordinates and highlights: one of [BoardThemes]
 */
@Composable
fun ChessBoard(
    position: BoardPosition,
    modifier: Modifier = Modifier,
    bottomSide: PieceColor = PieceColor.White,
    movableSide: PieceColor? = null,
    legalDestinations: (from: Square) -> Set<Square> = { emptySet() },
    isPromotion: (from: Square, to: Square) -> Boolean = { _, _ -> false },
    onMove: (move: BoardMove) -> Unit = {},
    highlights: BoardHighlights = BoardHighlights.None,
    showLegalDestinations: Boolean = true,
    showCoordinates: Boolean = true,
    animate: Boolean = true,
    pieceSet: PieceSet = SvgPieceSet.Default,
    theme: BoardTheme = BoardTheme.Brown,
) {
    val state = remember { ChessBoardState(position) }
    state.update(position, bottomSide, movableSide, legalDestinations, isPromotion, onMove, animate)

    val painters = rememberPiecePainters(pieceSet)

    val batch = state.batch
    LaunchedEffect(batch) {
        if (batch != null) {
            batch.progress.animateTo(1f, tween(SLIDE_MILLIS, easing = FastOutSlowInEasing))
            state.onBatchFinished(batch)
        }
    }

    Box(
        modifier
            .aspectRatio(1f)
            // A dragged piece may be drawn outside the board: keep it above the board's neighbours.
            .zIndex(if (state.drag != null) 1f else 0f)
            .testTag(BoardTestTags.Board)
            .pointerInput(state) { boardGestures(state) },
    ) {
        // Each layer redraws on its own, so a drag redraws one piece, and nothing is recomposed.
        val layer = Modifier.matchParentSize()
        BoardLayer(state, highlights, showLegalDestinations, showCoordinates, theme, layer)
        PiecesLayer(state, painters, layer)
        SquareGrid(state, layer)
        MovingLayer(state, painters, highlights, theme, layer)
        PromotionChooser(state, painters, layer)
    }
}

/** How long a piece takes to slide to its square. */
private const val SLIDE_MILLIS = 220

/** Reads taps and drags for the whole board: the squares themselves take no touches. */
private suspend fun PointerInputScope.boardGestures(state: ChessBoardState) {
    awaitEachGesture {
        val down = awaitFirstDown()
        val square = squareUnder(down, state) ?: return@awaitEachGesture
        when (val kind = state.onDown(square)) {
            Down.Ignored -> Unit

            Down.Elsewhere -> {
                val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                if (squareUnder(up, state) == square) {
                    up.consume()
                    state.onTap(square)
                }
            }

            is Down.OnPiece -> {
                down.consume()
                followPiece(state, down, square, kind.wasSelected)
            }
        }
    }
}

/** Follows the finger that went down on the piece on [from], until it comes up: a tap or a drag. */
private suspend fun AwaitPointerEventScope.followPiece(
    state: ChessBoardState,
    down: PointerInputChange,
    from: Square,
    wasSelected: Boolean,
) {
    val epoch = state.epoch
    var dragging = false
    try {
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            // The position changed under the finger: the rest of this touch means nothing.
            val alive = state.epoch == epoch
            if (!alive) dragging = false

            if (!change.pressed) {
                change.consume()
                if (alive && dragging) {
                    dragging = false
                    val cell = size.width / 8f
                    val bottomSide = state.bottomSide
                    state.endDrag(
                        target = squareUnder(change, state),
                        dropFile = flipFile(change.position.x / cell - 0.5f, bottomSide),
                        dropRank = flipRank(change.position.y / cell - 0.5f - ChessBoardState.DRAG_LIFT, bottomSide),
                    )
                } else if (alive) {
                    state.onPieceTapped(wasSelected)
                }
                break
            }

            if (alive) {
                val moved = (change.position - down.position).getDistance()
                if (!dragging && moved > viewConfiguration.touchSlop) {
                    dragging = true
                    state.startDrag(from, change.position)
                }
                if (dragging) state.dragTo(change.position, squareUnder(change, state))
            }
            change.consume()
        }
    } finally {
        if (dragging) state.cancelDrag()
    }
}

private fun AwaitPointerEventScope.squareUnder(change: PointerInputChange, state: ChessBoardState): Square? =
    squareAtPoint(change.position.x, change.position.y, size.width.toFloat(), state.bottomSide)

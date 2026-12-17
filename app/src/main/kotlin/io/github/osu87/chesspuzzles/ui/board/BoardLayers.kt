package io.github.osu87.chesspuzzles.ui.board

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer

/*
 * The board is drawn in layers, each of which redraws only when something it shows changes: the
 * squares with their highlights and coordinates, the pieces standing on their squares, the
 * player's arrows (on a board that takes them), and on top whatever is moving (sliding pieces, the
 * dragged piece) with the move marks.
 */

/** The twelve painters of a piece set, looked up by piece. */
@Stable
internal class PiecePainters(private val painters: List<Painter>) {
    operator fun get(piece: Piece): Painter = painters[piece.color.ordinal * PieceType.entries.size + piece.type.ordinal]
}

@Composable
internal fun rememberPiecePainters(pieceSet: PieceSet): PiecePainters {
    val painters = ArrayList<Painter>(12)
    for (color in PieceColor.entries) {
        for (type in PieceType.entries) {
            painters += pieceSet.painter(Piece(color, type))
        }
    }
    return remember(painters) { PiecePainters(painters) }
}

/** The squares, the highlights painted on them, the coordinates, and the marks for legal destinations. */
@Composable
internal fun BoardLayer(
    state: ChessBoardState,
    highlights: BoardHighlights,
    showLegalDestinations: Boolean,
    showCoordinates: Boolean,
    theme: BoardTheme,
    modifier: Modifier,
) {
    val measurer = rememberTextMeasurer(cacheSize = 16)
    Spacer(
        modifier
            .clipToBounds()
            .drawWithCache {
                val side = size.minDimension
                val cell = side / 8f
                val labels = if (showCoordinates && cell > 0f) {
                    val style = TextStyle(fontSize = (cell * COORDINATE_SIZE).toSp(), fontWeight = FontWeight.Bold)
                    CoordinateLabels(
                        files = ('a'..'h').map { measurer.measure(it.toString(), style) },
                        ranks = ('1'..'8').map { measurer.measure(it.toString(), style) },
                    )
                } else {
                    null
                }
                val squares = BoardSquaresPainter(theme, side)
                onDrawBehind {
                    val bottomSide = state.bottomSide
                    fun rectOf(square: Square) = cellRect(square.column(bottomSide), square.row(bottomSide), side)

                    with(squares) { draw() }

                    val marked = setOfNotNull(highlights.wrongMove, highlights.correctMove)
                    highlights.lastMove?.let { move ->
                        if (move.from !in marked) fill(rectOf(move.from), theme.lastMove)
                        if (move.to !in marked) fill(rectOf(move.to), theme.lastMove)
                    }
                    highlights.hint?.let { drawHint(rectOf(it), theme.hint) }
                    state.selected?.let { fill(rectOf(it), theme.selected) }
                    highlights.correctMove?.let { fill(rectOf(it), theme.correctMove) }
                    highlights.wrongMove?.let { fill(rectOf(it), theme.wrongMove) }
                    highlights.check?.let { drawCheck(rectOf(it), theme.check) }

                    if (labels != null) drawCoordinates(labels, bottomSide, side, theme)

                    state.dragTarget?.let { drawCircle(theme.dragTarget, radius = cell * DRAG_TARGET_RADIUS, center = rectOf(it).center) }

                    if (showLegalDestinations) {
                        val shown = state.shown
                        for (square in state.destinations) {
                            val center = rectOf(square).center
                            if (shown[square] == null) {
                                drawCircle(theme.destination, radius = cell * DOT_RADIUS, center = center)
                            } else {
                                drawCircle(
                                    theme.destination,
                                    radius = cell * (0.5f - RING_WIDTH / 2f),
                                    center = center,
                                    style = Stroke(cell * RING_WIDTH),
                                )
                            }
                        }
                    }
                }
            },
    )
}

/** The pieces that are standing still. Kept as a picture, so that a drag does not redraw them. */
@Composable
internal fun PiecesLayer(state: ChessBoardState, painters: PiecePainters, modifier: Modifier) {
    Spacer(
        modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawBehind {
                val side = size.minDimension
                val cell = side / 8f
                val bottomSide = state.bottomSide
                val batch = state.batch
                val dragFrom = state.drag?.from
                val promotionSquare = state.promotion?.to
                for ((square, piece) in state.shown.pieces) {
                    // A piece in flight is drawn by the layer above. The promotion chooser stands
                    // in for the pawn on the promotion square.
                    if (square == promotionSquare || batch?.covers(square) == true) continue
                    drawPiece(
                        painter = painters[piece],
                        left = cellEdge(square.column(bottomSide), side),
                        top = cellEdge(square.row(bottomSide), side),
                        cell = cell,
                        // The dragged piece leaves a faint copy on its square.
                        alpha = if (square == dragFrom) GHOST_ALPHA else 1f,
                    )
                }
            },
    )
}

/** Pieces sliding or fading, the marks for a wrong and a correct move, and above all the dragged piece. */
@Composable
internal fun MovingLayer(
    state: ChessBoardState,
    painters: PiecePainters,
    highlights: BoardHighlights,
    theme: BoardTheme,
    modifier: Modifier,
) {
    Spacer(
        modifier
            .graphicsLayer { clip = false }
            .drawBehind {
                val side = size.minDimension
                val cell = side / 8f
                val bottomSide = state.bottomSide

                state.batch?.let { batch ->
                    val progress = batch.progress.value
                    for (fade in batch.fades) {
                        drawPiece(
                            painter = painters[fade.piece],
                            left = cellEdge(fade.square.column(bottomSide), side),
                            top = cellEdge(fade.square.row(bottomSide), side),
                            cell = cell,
                            alpha = 1f - progress,
                        )
                    }
                    for (flight in batch.flights) {
                        drawPiece(
                            painter = painters[flight.piece],
                            left = flipFile(flight.file(progress), bottomSide) * cell,
                            top = flipRank(flight.rank(progress), bottomSide) * cell,
                            cell = cell,
                            scale = flight.scale(progress),
                        )
                    }
                }

                highlights.correctMove?.let {
                    drawBadge(cellRect(it.column(bottomSide), it.row(bottomSide), side), theme.correctMove, tick = true)
                }
                highlights.wrongMove?.let {
                    drawBadge(cellRect(it.column(bottomSide), it.row(bottomSide), side), theme.wrongMove, tick = false)
                }

                state.drag?.let { drag ->
                    val pointer = state.dragPointer
                    drawPiece(
                        painter = painters[drag.piece],
                        left = pointer.x - cell / 2f,
                        top = pointer.y - cell / 2f - cell * ChessBoardState.DRAG_LIFT,
                        cell = cell,
                        scale = ChessBoardState.DRAG_SCALE,
                    )
                }
            },
    )
}

/**
 * The player's arrows, over the pieces, with the ring on the square an arrow is being started from
 * and the arrow following the finger. Only on a board that takes arrows. Its semantics list the
 * arrows for tests ([BoardSemantics]).
 */
@Composable
internal fun ArrowLayer(state: ChessBoardState, theme: BoardTheme, modifier: Modifier) {
    val arrows = state.arrows
    val from = state.arrowFrom
    Spacer(
        modifier
            .testTag(BoardTestTags.Arrows)
            .semantics {
                this[BoardSemantics.Arrows] = arrows.arrows.map { it.toString() }
                if (from != null) this[BoardSemantics.ArrowFrom] = from.name
            }
            .drawBehind {
                val side = size.minDimension
                val cell = side / 8f
                val bottomSide = state.bottomSide
                fun centre(square: Square) = Offset(
                    (cellEdge(square.column(bottomSide), side) + cellEdge(square.column(bottomSide) + 1, side)) / 2f,
                    (cellEdge(square.row(bottomSide), side) + cellEdge(square.row(bottomSide) + 1, side)) / 2f,
                )
                for (arrow in arrows.arrows) drawArrow(centre(arrow.from), centre(arrow.to), cell, theme.arrow)
                if (from != null) {
                    drawCircle(
                        theme.arrow,
                        radius = cell * (0.5f - ARROW_RING_WIDTH / 2f),
                        center = centre(from),
                        style = Stroke(cell * ARROW_RING_WIDTH),
                    )
                    val to = state.arrowTo
                    if (to != null && to != from) drawArrow(centre(from), centre(to), cell, theme.arrow)
                }
            },
    )
}

/**
 * A straight arrow from [start] to near [end], [cell] being a square's width: a shaft and a head,
 * filled as one shape so that its see-through colour is even all over.
 */
private fun DrawScope.drawArrow(start: Offset, end: Offset, cell: Float, color: Color) {
    val length = (end - start).getDistance()
    if (length <= 0f) return
    val along = (end - start) / length
    val across = Offset(-along.y, along.x)
    val tip = end - along * (cell * ARROW_TIP_SHORT)
    val base = tip - along * (cell * ARROW_HEAD_LENGTH)
    val shaft = across * (cell * ARROW_SHAFT_WIDTH / 2f)
    val head = across * (cell * ARROW_HEAD_WIDTH / 2f)
    val path = Path().apply {
        moveTo(start.x + shaft.x, start.y + shaft.y)
        lineTo(base.x + shaft.x, base.y + shaft.y)
        lineTo(base.x + head.x, base.y + head.y)
        lineTo(tip.x, tip.y)
        lineTo(base.x - head.x, base.y - head.y)
        lineTo(base.x - shaft.x, base.y - shaft.y)
        lineTo(start.x - shaft.x, start.y - shaft.y)
        close()
    }
    drawPath(path, color)
}

private class CoordinateLabels(val files: List<TextLayoutResult>, val ranks: List<TextLayoutResult>)

/** The area of the square in [column] and [row] on a board [side] pixels wide. */
private fun cellRect(column: Int, row: Int, side: Float): Rect =
    Rect(cellEdge(column, side), cellEdge(row, side), cellEdge(column + 1, side), cellEdge(row + 1, side))

private fun DrawScope.fill(rect: Rect, color: Color) = drawRect(color, rect.topLeft, rect.size)

/**
 * Draws a piece. ([left], [top]) is the corner of the square it stands on, [cell] pixels wide;
 * with a [scale] other than 1 the piece grows around the middle of that square.
 *
 * A piece set may keep a picture of every size it is asked for, so the painter is only ever asked
 * for two: the size of a square, and the size of a dragged piece. The sizes in between, while a
 * dropped piece settles on its square, are the larger picture drawn smaller.
 */
private fun DrawScope.drawPiece(
    painter: Painter,
    left: Float,
    top: Float,
    cell: Float,
    scale: Float = 1f,
    alpha: Float = 1f,
) {
    val asked = if (scale == 1f) 1f else ChessBoardState.DRAG_SCALE
    val side = cell * asked
    val shrink = scale / asked
    val inset = (cell - cell * scale) / 2f
    withTransform({
        translate(left + inset, top + inset)
        if (shrink != 1f) scale(shrink, shrink, Offset.Zero)
    }) {
        with(painter) { draw(Size(side, side), alpha) }
    }
}

private fun DrawScope.drawHint(rect: Rect, color: Color) {
    fill(rect, color)
    val width = rect.width * 0.07f
    drawRect(
        color.copy(alpha = 1f),
        topLeft = rect.topLeft + Offset(width / 2f, width / 2f),
        size = Size(rect.width - width, rect.height - width),
        style = Stroke(width),
    )
}

private fun DrawScope.drawCheck(rect: Rect, color: Color) {
    drawRect(
        brush = Brush.radialGradient(
            0f to color,
            0.3f to color.copy(alpha = color.alpha * 0.9f),
            0.9f to color.copy(alpha = 0f),
            center = rect.center,
            radius = rect.width * 0.72f,
        ),
        topLeft = rect.topLeft,
        size = rect.size,
    )
}

/** Rank numbers in the top-left corner of the left column, file letters in the bottom-right corner of the bottom row. */
private fun DrawScope.drawCoordinates(labels: CoordinateLabels, bottomSide: PieceColor, side: Float, theme: BoardTheme) {
    val margin = side / 8f * 0.045f
    fun colorOn(column: Int, row: Int) = if (isDarkCell(column, row)) theme.coordinateOnDark else theme.coordinateOnLight
    for (row in 0..7) {
        val label = labels.ranks[squareAt(0, row, bottomSide).rank]
        drawText(label, colorOn(0, row), Offset(margin, cellEdge(row, side)))
    }
    for (column in 0..7) {
        val label = labels.files[squareAt(column, 7, bottomSide).file]
        drawText(
            label,
            colorOn(column, 7),
            Offset(cellEdge(column + 1, side) - margin - label.size.width, side - label.size.height),
        )
    }
}

/** A round badge in the top-right corner of the square: a tick, or a cross. */
private fun DrawScope.drawBadge(rect: Rect, color: Color, tick: Boolean) {
    val radius = rect.width * 0.17f
    // The white rim is 1.13 radii wide: 1.25 keeps all of it inside the square.
    val center = Offset(rect.right - radius * 1.25f, rect.top + radius * 1.25f)
    drawCircle(Color.White, radius * 1.13f, center)
    drawCircle(color.copy(alpha = 1f), radius, center)
    val width = radius * 0.28f
    if (tick) {
        val path = Path().apply {
            moveTo(center.x - radius * 0.50f, center.y + radius * 0.04f)
            lineTo(center.x - radius * 0.15f, center.y + radius * 0.38f)
            lineTo(center.x + radius * 0.50f, center.y - radius * 0.34f)
        }
        drawPath(path, Color.White, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
    } else {
        val reach = radius * 0.38f
        drawLine(Color.White, center - Offset(reach, reach), center + Offset(reach, reach), width, StrokeCap.Round)
        drawLine(Color.White, center + Offset(-reach, reach), center + Offset(reach, -reach), width, StrokeCap.Round)
    }
}

// Sizes in units of a board square.
private const val COORDINATE_SIZE = 0.18f
private const val DOT_RADIUS = 0.16f
private const val RING_WIDTH = 0.09f
private const val DRAG_TARGET_RADIUS = 1.0f
private const val GHOST_ALPHA = 0.35f
private const val ARROW_SHAFT_WIDTH = 0.2f
private const val ARROW_HEAD_WIDTH = 0.56f
private const val ARROW_HEAD_LENGTH = 0.42f
private const val ARROW_TIP_SHORT = 0.12f
private const val ARROW_RING_WIDTH = 0.09f

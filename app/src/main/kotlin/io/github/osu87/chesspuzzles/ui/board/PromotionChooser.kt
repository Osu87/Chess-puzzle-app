package io.github.osu87.chesspuzzles.ui.board

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt

/** The pieces a pawn can become, in the order they are offered: the queen is on the promotion square. */
internal val PromotionChoices = listOf(PieceType.Queen, PieceType.Knight, PieceType.Rook, PieceType.Bishop)

/**
 * The choice of piece for a promotion, laid over the board: the four pieces in a line from the
 * promotion square towards the middle of the board, and the rest of the board dimmed. Tapping a
 * piece chooses it; tapping the dimmed board cancels. Shows nothing unless a promotion is waiting.
 */
@Composable
internal fun PromotionChooser(state: ChessBoardState, painters: PiecePainters, modifier: Modifier) {
    val choice = state.promotion ?: return
    val bottomSide = state.bottomSide
    Layout(
        content = {
            Box(
                Modifier
                    .testTag(BoardTestTags.PromotionCancel)
                    .pointerInput(state) { detectTapGestures { state.cancelPromotion() } }
                    .semantics {
                        contentDescription = "Cancel promotion"
                        onClick {
                            state.cancelPromotion()
                            true
                        }
                    }
                    .drawBehind { drawRect(Scrim) },
            )
            for (type in PromotionChoices) {
                val piece = Piece(choice.color, type)
                PromotionOption(piece, painters[piece]) { state.choosePromotion(type) }
            }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val side = minOf(constraints.maxWidth, constraints.maxHeight)
        fun edge(index: Int) = cellEdge(index, side.toFloat()).roundToInt()
        val column = choice.to.column(bottomSide)
        val firstRow = choice.to.row(bottomSide)
        val step = if (firstRow < 4) 1 else -1
        val scrim = measurables.first().measure(Constraints.fixed(side, side))
        val options = measurables.drop(1).mapIndexed { index, measurable ->
            val row = firstRow + index * step
            measurable.measure(Constraints.fixed(edge(column + 1) - edge(column), edge(row + 1) - edge(row)))
        }
        layout(side, side) {
            scrim.place(0, 0)
            options.forEachIndexed { index, option ->
                option.place(edge(column), edge(firstRow + index * step))
            }
        }
    }
}

@Composable
private fun PromotionOption(piece: Piece, painter: Painter, onChoose: () -> Unit) {
    Box(
        Modifier
            .testTag(BoardTestTags.promotion(piece.type))
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onChoose)
            .semantics { contentDescription = "Promote to ${piece.type.name.lowercase()}" }
            .drawBehind {
                drawCircle(OptionBackground)
                val side = size.minDimension * OPTION_PIECE_SIZE
                translate((size.width - side) / 2f, (size.height - side) / 2f) {
                    with(painter) { draw(Size(side, side)) }
                }
            },
    )
}

private val Scrim = Color(0x99000000)
private val OptionBackground = Color(0xFFD0CEC8)
private const val OPTION_PIECE_SIZE = 0.92f

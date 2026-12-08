package io.github.osu87.chesspuzzles.ui.board

import kotlin.test.Test
import kotlin.test.assertEquals

/** What screen readers and UI tests are told about a square. */
class BoardSquaresTest {

    @Test
    fun `a square is described by its name and the piece on it`() {
        assertEquals("e4, white knight", describeSquare(Square("e4"), Piece(PieceColor.White, PieceType.Knight)))
        assertEquals("d8, black queen", describeSquare(Square("d8"), Piece(PieceColor.Black, PieceType.Queen)))
        assertEquals("a2, white pawn", describeSquare(Square("a2"), Piece(PieceColor.White, PieceType.Pawn)))
    }

    @Test
    fun `an empty square says so`() {
        assertEquals("h5, empty", describeSquare(Square("h5"), null))
    }

    @Test
    fun `test tags name the square and the promotion piece`() {
        assertEquals("square-e4", BoardTestTags.square(Square("e4")))
        assertEquals("promotion-queen", BoardTestTags.promotion(PieceType.Queen))
        assertEquals("promotion-knight", BoardTestTags.promotion(PieceType.Knight))
    }

    @Test
    fun `the promotion chooser offers queen, knight, rook and bishop`() {
        assertEquals(
            setOf(PieceType.Queen, PieceType.Rook, PieceType.Bishop, PieceType.Knight),
            PromotionChoices.toSet(),
        )
        assertEquals(PieceType.Queen, PromotionChoices.first())
    }
}

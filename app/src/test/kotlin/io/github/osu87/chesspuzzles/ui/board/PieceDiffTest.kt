package io.github.osu87.chesspuzzles.ui.board

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The comparison behind the animations: which pieces slide, and which fade out. */
class PieceDiffTest {

    private val whitePawn = Piece(PieceColor.White, PieceType.Pawn)
    private val blackPawn = Piece(PieceColor.Black, PieceType.Pawn)

    private fun diff(old: String, new: String) = diffPositions(BoardPosition.fromFen(old), BoardPosition.fromFen(new))

    private fun slide(piece: Piece, from: String, to: String) = Slide(piece, Square(from), Square(to))

    private fun removal(piece: Piece, square: String) = Removal(piece, Square(square))

    private fun PositionDiff.slideSet() = slides.toSet().also { assertEquals(it.size, slides.size, "a slide is listed twice") }

    @Test
    fun `the same position twice changes nothing`() {
        val result = diff("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR", "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR")
        assertTrue(result.isEmpty)
    }

    @Test
    fun `a plain move is one slide`() {
        val result = diff(
            "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR",
            "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR",
        )
        assertEquals(listOf(slide(whitePawn, "e2", "e4")), result.slides)
        assertEquals(emptyList(), result.removals)
    }

    @Test
    fun `a capture slides the capturing piece and removes the captured one`() {
        val result = diff("4k3/8/8/3p4/4P3/8/8/4K3", "4k3/8/8/3P4/8/8/8/4K3")
        assertEquals(listOf(slide(whitePawn, "e4", "d5")), result.slides)
        assertEquals(listOf(removal(blackPawn, "d5")), result.removals)
    }

    @Test
    fun `a rook capturing a rook is still one slide and one removal`() {
        val whiteRook = Piece(PieceColor.White, PieceType.Rook)
        val blackRook = Piece(PieceColor.Black, PieceType.Rook)
        val result = diff("r3k3/8/8/8/8/8/8/R3K3", "R3k3/8/8/8/8/8/8/4K3")
        assertEquals(listOf(slide(whiteRook, "a1", "a8")), result.slides)
        assertEquals(listOf(removal(blackRook, "a8")), result.removals)
    }

    @Test
    fun `castling slides the king and the rook`() {
        val king = Piece(PieceColor.White, PieceType.King)
        val rook = Piece(PieceColor.White, PieceType.Rook)

        val short = diff("4k3/8/8/8/8/8/8/R3K2R", "4k3/8/8/8/8/8/8/R4RK1")
        assertEquals(setOf(slide(king, "e1", "g1"), slide(rook, "h1", "f1")), short.slideSet())
        assertEquals(emptyList(), short.removals)

        val long = diff("4k3/8/8/8/8/8/8/R3K2R", "4k3/8/8/8/8/8/8/2KR3R")
        assertEquals(setOf(slide(king, "e1", "c1"), slide(rook, "a1", "d1")), long.slideSet())
        assertEquals(emptyList(), long.removals)
    }

    @Test
    fun `black castling slides the king and the rook`() {
        val king = Piece(PieceColor.Black, PieceType.King)
        val rook = Piece(PieceColor.Black, PieceType.Rook)
        val result = diff("r3k2r/8/8/8/8/8/8/4K3", "2kr3r/8/8/8/8/8/8/4K3")
        assertEquals(setOf(slide(king, "e8", "c8"), slide(rook, "a8", "d8")), result.slideSet())
    }

    @Test
    fun `en passant slides the pawn and removes the pawn beside it`() {
        val result = diff("4k3/8/8/3pP3/8/8/8/4K3", "4k3/8/3P4/8/8/8/8/4K3")
        assertEquals(listOf(slide(whitePawn, "e5", "d6")), result.slides)
        assertEquals(listOf(removal(blackPawn, "d5")), result.removals)
    }

    @Test
    fun `a promotion slides the pawn to the square of the new piece`() {
        val result = diff("4k3/P7/8/8/8/8/8/4K3", "Q3k3/8/8/8/8/8/8/4K3")
        assertEquals(listOf(slide(whitePawn, "a7", "a8")), result.slides)
        assertEquals(emptyList(), result.removals)
    }

    @Test
    fun `a promotion to a knight, by black, is a pawn sliding too`() {
        val result = diff("4k3/8/8/8/8/8/2p5/4K3", "4k3/8/8/8/8/8/8/2n1K3")
        assertEquals(listOf(slide(blackPawn, "c2", "c1")), result.slides)
        assertEquals(emptyList(), result.removals)
    }

    @Test
    fun `a promotion with a capture slides the pawn and removes the captured piece`() {
        val blackKnight = Piece(PieceColor.Black, PieceType.Knight)
        val result = diff("1n2k3/P7/8/8/8/8/8/4K3", "1Q2k3/8/8/8/8/8/8/4K3")
        assertEquals(listOf(slide(whitePawn, "a7", "b8")), result.slides)
        assertEquals(listOf(removal(blackKnight, "b8")), result.removals)
    }

    @Test
    fun `a promotion taken back slides the pawn back and lets the captured piece reappear`() {
        val result = diff("1Q2k3/8/8/8/8/8/8/4K3", "1n2k3/P7/8/8/8/8/8/4K3")
        assertEquals(listOf(slide(whitePawn, "b8", "a7")), result.slides)
        assertEquals(emptyList(), result.removals)
    }

    @Test
    fun `a queen that was already on the board is not mistaken for a promotion`() {
        val queen = Piece(PieceColor.White, PieceType.Queen)
        // The queen goes from d1 to d8 while a pawn stands on c7: the queen slides, the pawn stays.
        val result = diff("4k3/2P5/8/8/8/8/8/3QK3", "3Qk3/2P5/8/8/8/8/8/4K3")
        assertEquals(listOf(slide(queen, "d1", "d8")), result.slides)
        assertEquals(emptyList(), result.removals)
    }

    @Test
    fun `a move taken back slides the piece home`() {
        val knight = Piece(PieceColor.White, PieceType.Knight)
        val result = diff(
            "rnbqkbnr/pppppppp/8/8/8/5N2/PPPPPPPP/RNBQKB1R",
            "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR",
        )
        assertEquals(listOf(slide(knight, "f3", "g1")), result.slides)
        assertEquals(emptyList(), result.removals)
    }

    @Test
    fun `a capture taken back slides the piece home and the captured piece just reappears`() {
        val result = diff("4k3/8/8/3P4/8/8/8/4K3", "4k3/8/8/3p4/4P3/8/8/4K3")
        assertEquals(listOf(slide(whitePawn, "d5", "e4")), result.slides)
        assertEquals(emptyList(), result.removals)
    }

    @Test
    fun `of two identical pieces the nearer one is the one that moved`() {
        val rook = Piece(PieceColor.White, PieceType.Rook)
        // Rooks on a1 and h1; one appears on g1. It came from h1.
        val near = diff("4k3/8/8/8/8/8/8/R6R", "4k3/8/8/8/8/8/8/R5R1")
        assertEquals(listOf(slide(rook, "h1", "g1")), near.slides)

        // Both rooks move: each goes to the square nearer to it.
        val both = diff("4k3/8/8/8/8/8/8/R6R", "4k3/8/8/8/8/8/8/1R4R1")
        assertEquals(setOf(slide(rook, "a1", "b1"), slide(rook, "h1", "g1")), both.slideSet())
    }

    @Test
    fun `a pawn exchanged for a piece on the square it stands on is a replacement, not a move`() {
        // What the board shows after the user has put a pawn on a8, against the caller's answer.
        val result = diff("P3k3/8/8/8/8/8/8/4K3", "Q3k3/8/8/8/8/8/8/4K3")
        assertTrue(result.isEmpty)
    }

    @Test
    fun `after the user's own castling move only the rook is left to slide`() {
        val rook = Piece(PieceColor.White, PieceType.Rook)
        // The board already shows the king on g1.
        val result = diff("4k3/8/8/8/8/8/8/R5KR", "4k3/8/8/8/8/8/8/R4RK1")
        assertEquals(listOf(slide(rook, "h1", "f1")), result.slides)
        assertEquals(emptyList(), result.removals)
    }

    @Test
    fun `after the user's own en passant move only the captured pawn is left to remove`() {
        // The board already shows the pawn on d6.
        val result = diff("4k3/8/3P4/3p4/8/8/8/4K3", "4k3/8/3P4/8/8/8/8/4K3")
        assertEquals(emptyList(), result.slides)
        assertEquals(listOf(removal(blackPawn, "d5")), result.removals)
    }

    @Test
    fun `two moves at once are two slides`() {
        val knight = Piece(PieceColor.Black, PieceType.Knight)
        val result = diff(
            "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR",
            "rnbqkb1r/pppppppp/5n2/8/4P3/8/PPPP1PPP/RNBQKBNR",
        )
        assertEquals(setOf(slide(whitePawn, "e2", "e4"), slide(knight, "g8", "f6")), result.slideSet())
        assertEquals(emptyList(), result.removals)
    }
}

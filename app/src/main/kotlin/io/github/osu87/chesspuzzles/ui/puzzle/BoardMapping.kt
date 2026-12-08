package io.github.osu87.chesspuzzles.ui.puzzle

import io.github.osu87.chesspuzzles.core.chess.Color
import io.github.osu87.chesspuzzles.core.chess.Move
import io.github.osu87.chesspuzzles.core.chess.Position
import io.github.osu87.chesspuzzles.ui.board.BoardMove
import io.github.osu87.chesspuzzles.ui.board.BoardPosition
import io.github.osu87.chesspuzzles.ui.board.PieceColor
import io.github.osu87.chesspuzzles.core.chess.PieceType as CorePieceType
import io.github.osu87.chesspuzzles.core.chess.Square as CoreSquare
import io.github.osu87.chesspuzzles.ui.board.PieceType as BoardPieceType
import io.github.osu87.chesspuzzles.ui.board.Square as BoardSquare

/*
 * Between the chess model of :core and the board's own small model. Both number the squares from
 * a1 = 0 along the rank to h8 = 63.
 */

internal fun Position.toBoard(): BoardPosition = BoardPosition.fromFen(fen)

internal fun CoreSquare.toBoard(): BoardSquare = BoardSquare(ordinal)

internal fun BoardSquare.toCore(): CoreSquare = CoreSquare.entries[index]

internal fun Color.toBoard(): PieceColor = if (this == Color.WHITE) PieceColor.White else PieceColor.Black

internal fun Move.toBoard(): BoardMove = BoardMove(from.toBoard(), to.toBoard(), promotion?.toBoard())

internal fun BoardMove.toCore(): Move = Move(from.toCore(), to.toCore(), promotion?.toCore())

internal fun CorePieceType.toBoard(): BoardPieceType = when (this) {
    CorePieceType.KING -> BoardPieceType.King
    CorePieceType.QUEEN -> BoardPieceType.Queen
    CorePieceType.ROOK -> BoardPieceType.Rook
    CorePieceType.BISHOP -> BoardPieceType.Bishop
    CorePieceType.KNIGHT -> BoardPieceType.Knight
    CorePieceType.PAWN -> BoardPieceType.Pawn
}

internal fun BoardPieceType.toCore(): CorePieceType = when (this) {
    BoardPieceType.King -> CorePieceType.KING
    BoardPieceType.Queen -> CorePieceType.QUEEN
    BoardPieceType.Rook -> CorePieceType.ROOK
    BoardPieceType.Bishop -> CorePieceType.BISHOP
    BoardPieceType.Knight -> CorePieceType.KNIGHT
    BoardPieceType.Pawn -> CorePieceType.PAWN
}

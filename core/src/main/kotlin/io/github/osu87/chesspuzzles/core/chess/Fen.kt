package io.github.osu87.chesspuzzles.core.chess

/**
 * Checks a FEN and returns it tidied, ready to hand to chesslib.
 *
 * chesslib itself accepts almost anything: a rank with nine squares, a side to move of `x`, a
 * position without kings (which then fails later, in move generation), and castling rights with no
 * rook to castle with (for which it generates castling moves anyway). So everything is checked
 * here first.
 *
 * Tidying, so that equal positions get equal FENs:
 * - a missing halfmove clock becomes 0 and a missing or zero move number becomes 1;
 * - castling rights are written in the order `KQkq`, and a right is dropped when the king or that
 *   rook is not on its starting square;
 * - the en passant square is dropped when no pawn has just made a double step past it. (Whether a
 *   capture there is actually legal is decided later, by [Position].)
 *
 * @throws IllegalArgumentException if [fen] is not a position that can be played from.
 */
internal fun tidyFen(fen: String): String {
    val fields = fen.trim().split(WHITESPACE)
    require(fields.size in 4..6) { "A FEN has 4 to 6 fields, this has ${fields.size}: '$fen'" }

    val squares = parsePlacement(fields[0], fen)

    val sideToMove = when (fields[1]) {
        "w" -> Color.WHITE
        "b" -> Color.BLACK
        else -> throw IllegalArgumentException("Side to move must be 'w' or 'b': '$fen'")
    }

    val castling = tidyCastling(fields[2], squares, fen)
    val enPassant = tidyEnPassant(fields[3], squares, sideToMove, fen)

    val halfMoveClock = if (fields.size > 4) fields[4].toIntOrNull() else 0
    require(halfMoveClock != null && halfMoveClock >= 0) { "Bad halfmove clock: '$fen'" }
    val fullMoveNumber = if (fields.size > 5) fields[5].toIntOrNull() else 1
    require(fullMoveNumber != null && fullMoveNumber >= 0) { "Bad move number: '$fen'" }

    val side = if (sideToMove == Color.WHITE) "w" else "b"
    return "${fields[0]} $side $castling $enPassant $halfMoveClock ${maxOf(fullMoveNumber, 1)}"
}

private val WHITESPACE = Regex("\\s+")

/** Reads the piece placement field into 64 squares (index = [Square.ordinal]) and checks it. */
private fun parsePlacement(placement: String, fen: String): Array<Piece?> {
    val ranks = placement.split('/')
    require(ranks.size == 8) { "A FEN has 8 ranks, this has ${ranks.size}: '$fen'" }

    val squares = arrayOfNulls<Piece>(64)
    for ((index, text) in ranks.withIndex()) {
        val rank = 7 - index // FEN starts at rank 8
        var file = 0
        for (c in text) {
            if (c in '1'..'8') {
                file += c - '0'
            } else {
                val piece = Piece.fromFenCharOrNull(c)
                    ?: throw IllegalArgumentException("Unknown piece '$c': '$fen'")
                require(file < 8) { "Rank ${rank + 1} has more than 8 squares: '$fen'" }
                require(piece.type != PieceType.PAWN || rank in 1..6) { "A pawn on rank ${rank + 1}: '$fen'" }
                squares[rank * 8 + file] = piece
                file++
            }
        }
        require(file == 8) { "Rank ${rank + 1} does not have 8 squares: '$fen'" }
    }

    for (color in Color.entries) {
        val kings = squares.count { it == Piece(color, PieceType.KING) }
        require(kings == 1) { "${color.name.lowercase()} has $kings kings: '$fen'" }
    }
    return squares
}

/** Checks the castling field and keeps only the rights whose king and rook are still at home. */
private fun tidyCastling(field: String, squares: Array<Piece?>, fen: String): String {
    if (field == "-") return "-"
    require(field.all { it in "KQkq" } && field.toSet().size == field.length) {
        "Castling rights must be '-' or letters from KQkq: '$fen'"
    }

    fun atHome(king: Square, rook: Square, color: Color) =
        squares[king.ordinal] == Piece(color, PieceType.KING) &&
            squares[rook.ordinal] == Piece(color, PieceType.ROOK)

    val kept = buildString {
        if ('K' in field && atHome(Square.E1, Square.H1, Color.WHITE)) append('K')
        if ('Q' in field && atHome(Square.E1, Square.A1, Color.WHITE)) append('Q')
        if ('k' in field && atHome(Square.E8, Square.H8, Color.BLACK)) append('k')
        if ('q' in field && atHome(Square.E8, Square.A8, Color.BLACK)) append('q')
    }
    return kept.ifEmpty { "-" }
}

/**
 * Checks the en passant field and keeps the square only when the other side's pawn stands right in
 * front of it with its starting square and the en passant square empty, as after a double step.
 */
private fun tidyEnPassant(field: String, squares: Array<Piece?>, sideToMove: Color, fen: String): String {
    if (field == "-") return "-"
    val square = Square.parseOrNull(field)
        ?: throw IllegalArgumentException("En passant must be '-' or a square: '$fen'")

    // White to move: Black's pawn went from rank 7 over rank 6 to rank 5. Black to move: 2, 3, 4.
    val whiteToMove = sideToMove == Color.WHITE
    val passedRank = if (whiteToMove) 5 else 2
    val pawnRank = if (whiteToMove) 4 else 3
    val startRank = if (whiteToMove) 6 else 1
    val afterDoubleStep = square.rank == passedRank &&
        squares[square.ordinal] == null &&
        squares[startRank * 8 + square.file] == null &&
        squares[pawnRank * 8 + square.file] == Piece(sideToMove.opposite, PieceType.PAWN)
    return if (afterDoubleStep) field else "-"
}

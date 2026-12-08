package io.github.osu87.chesspuzzles.core.chess

/**
 * [move] in standard algebraic notation, together with the position after it.
 *
 * Written here rather than taken from chesslib so that it follows the usual rules exactly: a piece
 * is told apart from another of its kind only when that other piece could legally make the move
 * too, by file if that is enough, else by rank, else by both.
 *
 * @throws IllegalArgumentException if [move] is not legal in [position].
 */
internal fun sanAndNext(position: Position, move: Move): Pair<String, Position> {
    val next = position.play(move)
    val piece = checkNotNull(position.pieceAt(move.from))

    val san = StringBuilder()
    if (position.isCastling(move)) {
        san.append(if (move.to.file > move.from.file) "O-O" else "O-O-O")
    } else {
        val capture = position.isCapture(move)
        if (piece.type == PieceType.PAWN) {
            if (capture) san.append(move.from.fileChar)
        } else {
            san.append(piece.type.sanLetter)
            val others = position.legalMoves.filter {
                it.to == move.to && it.from != move.from && position.pieceAt(it.from) == piece
            }
            when {
                others.isEmpty() -> Unit
                others.none { it.from.file == move.from.file } -> san.append(move.from.fileChar)
                others.none { it.from.rank == move.from.rank } -> san.append(move.from.rankChar)
                else -> san.append(move.from.algebraic)
            }
        }
        if (capture) san.append('x')
        san.append(move.to.algebraic)
        move.promotion?.let { san.append('=').append(it.sanLetter) }
    }

    if (next.isCheckmate) {
        san.append('#')
    } else if (next.isCheck) {
        san.append('+')
    }
    return san.toString() to next
}

/** Each of [moves] in standard algebraic notation, played one after another from [start]. */
internal fun sanOfLine(start: Position, moves: List<Move>): List<String> {
    val sans = ArrayList<String>(moves.size)
    var position = start
    for ((index, move) in moves.withIndex()) {
        require(position.isLegal(move)) { "Move ${index + 1} of the line, $move, is not legal in ${position.fen}" }
        val (san, next) = sanAndNext(position, move)
        sans += san
        position = next
    }
    return sans
}

/**
 * Joins [sans], a line played from [start], into text with move numbers: `12. Nf3 Nc6 13. Bb5+`, or
 * `12... Nc6 13. Bb5+` when Black moves first.
 */
internal fun numberedSan(start: Position, sans: List<String>): String {
    val text = StringBuilder()
    var number = start.fullMoveNumber
    var whiteToMove = start.sideToMove == Color.WHITE
    for ((index, san) in sans.withIndex()) {
        if (index > 0) text.append(' ')
        if (whiteToMove) {
            text.append(number).append(". ")
        } else if (index == 0) {
            text.append(number).append("... ")
        }
        text.append(san)
        if (!whiteToMove) number++
        whiteToMove = !whiteToMove
    }
    return text.toString()
}

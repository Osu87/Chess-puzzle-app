package io.github.osu87.chesspuzzles.core.chess

/**
 * A move from one square to another.
 *
 * Castling is the king's own move of two squares (`e1g1`, `e1c1`, `e8g8`, `e8c8`), and an en passant
 * capture is the pawn's move to the empty square behind the captured pawn. A move says nothing about
 * whether it is legal: ask a [Position].
 *
 * @property promotion The piece a pawn becomes when it reaches the last rank, otherwise null. A pawn
 *   move to the last rank without it is not legal: see [Position.isPromotion].
 * @throws IllegalArgumentException if [promotion] is a pawn or a king.
 */
data class Move(val from: Square, val to: Square, val promotion: PieceType? = null) {

    init {
        require(promotion == null || promotion in PieceType.PROMOTIONS) {
            "A pawn cannot promote to a ${promotion.toString().lowercase()}"
        }
    }

    /** The move in UCI form: `e2e4`, or `e7e8q` for a promotion. */
    val uci: String
        get() = from.algebraic + to.algebraic + (promotion?.letter ?: "")

    override fun toString(): String = uci

    companion object {
        /**
         * Reads a move in UCI form, as stored in the puzzle database and sent by Stockfish: `e2e4`,
         * `e7e8q`, castling as `e1g1`.
         *
         * @throws IllegalArgumentException if [uci] is not in that form.
         */
        fun fromUci(uci: String): Move =
            fromUciOrNull(uci) ?: throw IllegalArgumentException("Not a UCI move: '$uci'")

        /** Like [fromUci], but null when [uci] is not a move in UCI form. */
        fun fromUciOrNull(uci: String): Move? {
            if (uci.length != 4 && uci.length != 5) return null
            val from = Square.parseOrNull(uci.substring(0, 2)) ?: return null
            val to = Square.parseOrNull(uci.substring(2, 4)) ?: return null
            if (uci.length == 4) return Move(from, to)
            val promotion = PieceType.PROMOTIONS.firstOrNull { it.letter == uci[4] } ?: return null
            return Move(from, to, promotion)
        }
    }
}

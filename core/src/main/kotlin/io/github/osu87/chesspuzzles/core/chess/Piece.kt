package io.github.osu87.chesspuzzles.core.chess

/** The two sides. */
enum class Color {
    WHITE,
    BLACK;

    /** The other side. */
    val opposite: Color get() = if (this == WHITE) BLACK else WHITE
}

/**
 * The six kinds of piece.
 *
 * @property letter The lower-case letter used in UCI moves and FEN: `p n b r q k`.
 */
enum class PieceType(val letter: Char) {
    PAWN('p'),
    KNIGHT('n'),
    BISHOP('b'),
    ROOK('r'),
    QUEEN('q'),
    KING('k');

    /** The upper-case letter used in SAN (`N B R Q K`; `P` for a pawn, which SAN leaves out). */
    val sanLetter: Char get() = letter.uppercaseChar()

    companion object {
        /** What a pawn can promote to, in the order to offer the choice: queen, rook, bishop, knight. */
        val PROMOTIONS: List<PieceType> = listOf(QUEEN, ROOK, BISHOP, KNIGHT)

        /** The piece type for [letter] in either case, or null if it is not one of `p n b r q k`. */
        fun fromLetterOrNull(letter: Char): PieceType? {
            val lower = letter.lowercaseChar()
            return entries.firstOrNull { it.letter == lower }
        }
    }
}

/** A piece of one colour, such as a white knight. */
data class Piece(val color: Color, val type: PieceType) {

    /** The FEN letter: upper case for White (`K`), lower case for Black (`k`). */
    val fenChar: Char get() = if (color == Color.WHITE) type.sanLetter else type.letter

    override fun toString(): String = fenChar.toString()

    companion object {
        /** The piece for a FEN letter (`K` is the white king, `k` the black one), or null. */
        fun fromFenCharOrNull(fenChar: Char): Piece? {
            val type = PieceType.fromLetterOrNull(fenChar) ?: return null
            return Piece(if (fenChar.isUpperCase()) Color.WHITE else Color.BLACK, type)
        }
    }
}

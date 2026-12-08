package io.github.osu87.chesspuzzles.core.chess

/**
 * One of the 64 squares of the board, in the order a1, b1 … h1, a2 … h8.
 *
 * The enum names are upper case (`E4`); [algebraic] and [toString] give the usual lower-case name
 * (`e4`).
 */
enum class Square {
    A1, B1, C1, D1, E1, F1, G1, H1,
    A2, B2, C2, D2, E2, F2, G2, H2,
    A3, B3, C3, D3, E3, F3, G3, H3,
    A4, B4, C4, D4, E4, F4, G4, H4,
    A5, B5, C5, D5, E5, F5, G5, H5,
    A6, B6, C6, D6, E6, F6, G6, H6,
    A7, B7, C7, D7, E7, F7, G7, H7,
    A8, B8, C8, D8, E8, F8, G8, H8;

    /** The file (column): 0 for the a-file up to 7 for the h-file. */
    val file: Int get() = ordinal % 8

    /** The rank (row): 0 for rank 1 up to 7 for rank 8. */
    val rank: Int get() = ordinal / 8

    /** The file as a letter, `'a'` to `'h'`. */
    val fileChar: Char get() = 'a' + file

    /** The rank as a digit, `'1'` to `'8'`. */
    val rankChar: Char get() = '1' + rank

    /** True for a light square (h1 is light, a1 is dark). */
    val isLight: Boolean get() = (file + rank) % 2 == 1

    /** The square's name in lower case, such as `e4`. */
    val algebraic: String = name.lowercase()

    override fun toString(): String = algebraic

    companion object {
        /**
         * The square on [file] (0 = a … 7 = h) and [rank] (0 = rank 1 … 7 = rank 8).
         *
         * @throws IllegalArgumentException if either is outside 0..7.
         */
        fun of(file: Int, rank: Int): Square =
            ofOrNull(file, rank) ?: throw IllegalArgumentException("No square at file $file, rank $rank")

        /** Like [of], but null when [file] or [rank] is outside 0..7. */
        fun ofOrNull(file: Int, rank: Int): Square? =
            if (file in 0..7 && rank in 0..7) entries[rank * 8 + file] else null

        /**
         * The square with the lower-case name [text], such as `e4`.
         *
         * @throws IllegalArgumentException if [text] is not a square name.
         */
        fun parse(text: String): Square =
            parseOrNull(text) ?: throw IllegalArgumentException("Not a square: '$text'")

        /** Like [parse], but null when [text] is not a square name. */
        fun parseOrNull(text: String): Square? =
            if (text.length == 2) ofOrNull(text[0] - 'a', text[1] - '1') else null
    }
}

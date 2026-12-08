package io.github.osu87.chesspuzzles.ui.board

import androidx.compose.runtime.Immutable

/*
 * The board's own picture of a chess position. It is only what the board needs to draw and to
 * report a move: no rules, no side to move, no castling rights. The caller converts its chess
 * model to and from these types.
 */

/** One of the two sides. */
enum class PieceColor {
    White,
    Black;

    /** The other side. */
    val opposite: PieceColor get() = if (this == White) Black else White
}

/** The six kinds of piece. */
enum class PieceType { King, Queen, Rook, Bishop, Knight, Pawn }

/** A piece: its colour and its kind. */
@Immutable
data class Piece(val color: PieceColor, val type: PieceType)

/**
 * One of the 64 squares. [index] counts from a1 = 0 along the rank (b1 = 1, a2 = 8) to h8 = 63.
 * Build one from an index, from a name with `Square("e4")`, or from a file and rank with
 * `Square(file = 4, rank = 3)`.
 */
@JvmInline
value class Square(val index: Int) {

    init {
        require(index in 0..63) { "Square index out of range: $index" }
    }

    /** The file, 0 for the a-file to 7 for the h-file. */
    val file: Int get() = index and 7

    /** The rank, 0 for rank 1 to 7 for rank 8. */
    val rank: Int get() = index shr 3

    /** The square's name, such as "e4". */
    val name: String get() = "${'a' + file}${rank + 1}"

    override fun toString(): String = name
}

/** The square on [file] (0 = a-file) and [rank] (0 = rank 1). */
fun Square(file: Int, rank: Int): Square {
    require(file in 0..7 && rank in 0..7) { "No such square: file $file, rank $rank" }
    return Square(rank * 8 + file)
}

/** The square called [name], such as "e4". */
fun Square(name: String): Square {
    require(name.length == 2 && name[0] in 'a'..'h' && name[1] in '1'..'8') { "No such square: $name" }
    return Square(file = name[0] - 'a', rank = name[1] - '1')
}

/** The pieces on the board: each occupied square and the piece on it. */
@Immutable
data class BoardPosition(val pieces: Map<Square, Piece>) {

    /** The piece on [square], or null if the square is empty. */
    operator fun get(square: Square): Piece? = pieces[square]

    companion object {

        /** An empty board. */
        val Empty = BoardPosition(emptyMap())

        /** The starting position of a game. */
        val Start: BoardPosition by lazy { fromFen("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR") }

        /**
         * The pieces of a FEN. Only the first field (the piece placement) is read, so a full FEN
         * and a bare placement both work.
         *
         * @throws IllegalArgumentException if the placement is not eight ranks of eight squares
         */
        fun fromFen(fen: String): BoardPosition {
            val placement = fen.trim().substringBefore(' ')
            val ranks = placement.split('/')
            require(ranks.size == 8) { "FEN needs eight ranks: $fen" }
            val pieces = HashMap<Square, Piece>()
            for ((fromTop, text) in ranks.withIndex()) {
                var file = 0
                for (char in text) {
                    if (char in '1'..'8') {
                        file += char - '0'
                    } else {
                        require(file < 8) { "FEN rank is too long: $fen" }
                        pieces[Square(file, 7 - fromTop)] = pieceOfFen(char)
                            ?: throw IllegalArgumentException("Unknown piece '$char' in FEN: $fen")
                        file++
                    }
                }
                require(file == 8) { "FEN rank needs eight squares: $fen" }
            }
            return BoardPosition(pieces)
        }

        private fun pieceOfFen(char: Char): Piece? {
            val type = when (char.lowercaseChar()) {
                'k' -> PieceType.King
                'q' -> PieceType.Queen
                'r' -> PieceType.Rook
                'b' -> PieceType.Bishop
                'n' -> PieceType.Knight
                'p' -> PieceType.Pawn
                else -> return null
            }
            return Piece(if (char.isUpperCase()) PieceColor.White else PieceColor.Black, type)
        }
    }
}

/**
 * A move as the board sees it: from one square to another, and for a promotion the piece chosen.
 * Castling is the king's move (e1 to g1). Also used to say which move to highlight as the last one.
 */
@Immutable
data class BoardMove(val from: Square, val to: Square, val promotion: PieceType? = null) {

    /** The move in UCI notation, the form the puzzle database uses: "e2e4", "e7e8q". */
    val uci: String
        get() = from.name + to.name + when (promotion) {
            PieceType.Queen -> "q"
            PieceType.Rook -> "r"
            PieceType.Bishop -> "b"
            PieceType.Knight -> "n"
            else -> ""
        }
}

/** This position with the piece on [from] put on [to], replacing whatever stood there. */
internal fun BoardPosition.withMove(from: Square, to: Square): BoardPosition {
    val piece = pieces[from] ?: return this
    return BoardPosition(HashMap(pieces).apply { remove(from); put(to, piece) })
}

/** This position with [piece] on [square], replacing whatever stood there. */
internal fun BoardPosition.withPiece(square: Square, piece: Piece): BoardPosition =
    BoardPosition(HashMap(pieces).apply { put(square, piece) })

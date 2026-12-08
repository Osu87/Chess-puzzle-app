package io.github.osu87.chesspuzzles.core.chess

import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.Side
import java.util.Collections
import java.util.EnumMap
import kotlin.math.abs
import com.github.bhlangonijr.chesslib.Piece as LibPiece
import com.github.bhlangonijr.chesslib.PieceType as LibPieceType
import com.github.bhlangonijr.chesslib.Square as LibSquare
import com.github.bhlangonijr.chesslib.move.Move as LibMove

/**
 * A chess position: where the pieces are, whose move it is, and the castling and en passant rights.
 *
 * A position never changes. [play] returns a new one, so a position can be kept, compared and
 * handed between threads freely. Two positions are equal when their [fen] is equal.
 *
 * The rules come from chesslib, which stays hidden behind this class.
 */
class Position private constructor(board: Board) {

    private val squares: Array<Piece?> = Array(64) { PIECES[board.getPiece(LIB_SQUARES[it]).ordinal] }

    /** The side whose turn it is. */
    val sideToMove: Color = if (board.sideToMove == Side.WHITE) Color.WHITE else Color.BLACK

    /**
     * Every legal move, promotions once per piece (`e7e8q`, `e7e8r`, `e7e8b`, `e7e8n`). Empty when
     * the game is over by checkmate or stalemate.
     */
    val legalMoves: List<Move> = Collections.unmodifiableList(board.legalMoves().map(::fromLib))

    /** True when the side to move is in check (which includes checkmate). */
    val isCheck: Boolean = board.isKingAttacked

    /**
     * The position as FEN, in the form Lichess uses: all six fields, and the en passant square only
     * when an en passant capture is actually legal. Feeding it to [fromFen] gives an equal position.
     */
    val fen: String

    /** The move number from the FEN: 1 for both sides' first moves, going up after Black's move. */
    val fullMoveNumber: Int

    init {
        // chesslib writes the en passant square after every double step. Keep it only when a pawn
        // can really capture there, so that a position has one FEN however it was reached.
        val fields = board.fen.split(' ').toMutableList()
        val enPassant = Square.parseOrNull(fields[3])
        val canCapture = enPassant != null &&
            legalMoves.any { it.to == enPassant && squares[it.from.ordinal]?.type == PieceType.PAWN }
        if (!canCapture) fields[3] = "-"
        fen = fields.joinToString(" ")
        fullMoveNumber = fields[5].toInt()
    }

    /** The piece on [square], or null when it is empty. */
    fun pieceAt(square: Square): Piece? = squares[square.ordinal]

    /** Every occupied square with its piece, in the order a1, b1 … h8. */
    val pieces: Map<Square, Piece> by lazy {
        val map = EnumMap<Square, Piece>(Square::class.java)
        for (square in Square.entries) squares[square.ordinal]?.let { map[square] = it }
        Collections.unmodifiableMap(map)
    }

    /** The square [color]'s king is on. */
    fun kingSquare(color: Color): Square {
        val king = Piece(color, PieceType.KING)
        return Square.entries.first { squares[it.ordinal] == king }
    }

    /** True when the side to move is checkmated. */
    val isCheckmate: Boolean get() = isCheck && legalMoves.isEmpty()

    /** True when the side to move is not in check but has no legal move. */
    val isStalemate: Boolean get() = !isCheck && legalMoves.isEmpty()

    /** The square of the king that is in check (the side to move's), or null when there is no check. */
    val checkedKingSquare: Square? get() = if (isCheck) kingSquare(sideToMove) else null

    /** True when [move] is legal here. A promotion is legal only with [Move.promotion] set. */
    fun isLegal(move: Move): Boolean = move in legalMoves

    /** The legal moves of the piece on [from]; empty when there is none or it cannot move. */
    fun legalMovesFrom(from: Square): List<Move> = legalMoves.filter { it.from == from }

    /**
     * The squares the piece on [from] can legally move to: what to highlight when the player picks
     * it up. A promotion square appears once; a king that can castle has the square two files away.
     */
    fun legalDestinations(from: Square): Set<Square> =
        legalMoves.filter { it.from == from }.mapTo(LinkedHashSet()) { it.to }

    /**
     * True when moving from [from] to [to] is a legal pawn promotion. The caller then has to ask
     * which piece (see [PieceType.PROMOTIONS]) and put it in [Move.promotion]: without it the move
     * is not legal.
     */
    fun isPromotion(from: Square, to: Square): Boolean =
        legalMoves.any { it.from == from && it.to == to && it.promotion != null }

    /**
     * True when [move] is a king moving two squares to castle. Like [isEnPassant] and [isCapture]
     * this only looks at the squares, so it is meaningful for legal moves.
     */
    fun isCastling(move: Move): Boolean =
        squares[move.from.ordinal]?.type == PieceType.KING &&
            move.from.rank == move.to.rank &&
            abs(move.from.file - move.to.file) == 2

    /**
     * True when [move] is an en passant capture: a pawn moving diagonally to an empty square. The
     * captured pawn stands beside the capturing pawn, on `Square.of(move.to.file, move.from.rank)`.
     */
    fun isEnPassant(move: Move): Boolean =
        squares[move.from.ordinal]?.type == PieceType.PAWN &&
            move.from.file != move.to.file &&
            squares[move.to.ordinal] == null

    /** True when [move] takes a piece, en passant included. */
    fun isCapture(move: Move): Boolean = squares[move.to.ordinal] != null || isEnPassant(move)

    /**
     * The position after [move].
     *
     * @throws IllegalArgumentException if [move] is not legal here.
     */
    fun play(move: Move): Position =
        playOrNull(move) ?: throw IllegalArgumentException("$move is not legal in $fen")

    /** The position after [move], or null when [move] is not legal here. */
    fun playOrNull(move: Move): Position? {
        if (!isLegal(move)) return null
        val board = boardOf(fen)
        // doMove does not check the move (it would let a pawn reach the last rank and stay a
        // pawn), which is why legality is settled above, against chesslib's own list.
        board.doMove(toLib(move))
        return Position(board)
    }

    /**
     * [move] in standard algebraic notation: `Nf3`, `exd5`, `O-O`, `e8=Q+`, `Qh4#`.
     *
     * @throws IllegalArgumentException if [move] is not legal here.
     */
    fun san(move: Move): String = sanAndNext(this, move).first

    /**
     * A line of moves starting here, each in standard algebraic notation: `[Nf3, Nc6, Bb5]`.
     *
     * @throws IllegalArgumentException if a move is not legal when its turn comes.
     */
    fun sanLine(moves: List<Move>): List<String> = sanOfLine(this, moves)

    /**
     * A line of moves starting here as one string with move numbers: `12. Nf3 Nc6 13. Bb5+`, or
     * `12... Nc6 13. Bb5+` when Black moves first. Empty for no moves.
     *
     * @throws IllegalArgumentException if a move is not legal when its turn comes.
     */
    fun sanText(moves: List<Move>): String = numberedSan(this, sanOfLine(this, moves))

    override fun equals(other: Any?): Boolean = other is Position && other.fen == fen

    override fun hashCode(): Int = fen.hashCode()

    /** The [fen]. */
    override fun toString(): String = fen

    private fun toLib(move: Move): LibMove {
        val from = LIB_SQUARES[move.from.ordinal]
        val to = LIB_SQUARES[move.to.ordinal]
        val promotion = move.promotion ?: return LibMove(from, to)
        val side = if (sideToMove == Color.WHITE) Side.WHITE else Side.BLACK
        return LibMove(from, to, LibPiece.make(side, LIB_PIECE_TYPES.getValue(promotion)))
    }

    companion object {
        /** The starting position of a game. */
        val START: Position = fromFen("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1")

        /**
         * Reads a position from FEN. The halfmove clock and move number may be left out.
         *
         * The result's [fen] can differ from the text given, because it is tidied: castling rights
         * without a king and rook on their starting squares are dropped, and so is an en passant
         * square where no capture is possible.
         *
         * @throws IllegalArgumentException if [fen] is not a FEN, or is not a position a game can
         *   be in: each side needs exactly one king, no pawn stands on the first or last rank, and
         *   the side that has just moved is not in check.
         */
        fun fromFen(fen: String): Position {
            val tidy = tidyFen(fen)
            try {
                val board = boardOf(tidy)
                val mover = board.sideToMove
                val waitingKing = board.getKingSquare(mover.flip())
                require(board.squareAttackedBy(waitingKing, mover) == 0L) {
                    "The side that is not to move is in check: '$fen'"
                }
                return Position(board)
            } catch (e: IllegalArgumentException) {
                throw e
            } catch (e: RuntimeException) {
                // Not expected once tidyFen has passed the text, but chesslib reports a position it
                // cannot handle with exceptions of its own.
                throw IllegalArgumentException("Not a playable position: '$fen'", e)
            }
        }

        /** Like [fromFen], but null when [fen] is not a usable position. */
        fun fromFenOrNull(fen: String): Position? =
            try {
                fromFen(fen)
            } catch (_: IllegalArgumentException) {
                null
            }
    }
}

// The tables below are at file level, not in the companion object, so that they exist before
// Position.START is built.

// chesslib lists its squares in the same order as Square, followed by NONE.
private val LIB_SQUARES: Array<LibSquare> = Array(64) { LibSquare.squareAt(it) }

private val LIB_PIECE_TYPES: Map<PieceType, LibPieceType> = mapOf(
    PieceType.PAWN to LibPieceType.PAWN,
    PieceType.KNIGHT to LibPieceType.KNIGHT,
    PieceType.BISHOP to LibPieceType.BISHOP,
    PieceType.ROOK to LibPieceType.ROOK,
    PieceType.QUEEN to LibPieceType.QUEEN,
    PieceType.KING to LibPieceType.KING,
)

/** Our piece for each chesslib piece, by its ordinal; null for chesslib's NONE. */
private val PIECES: Array<Piece?> = LibPiece.values().map { lib ->
    if (lib == LibPiece.NONE) {
        null
    } else {
        val type = LIB_PIECE_TYPES.entries.first { it.value == lib.pieceType }.key
        Piece(if (lib.pieceSide == Side.WHITE) Color.WHITE else Color.BLACK, type)
    }
}.toTypedArray()

private fun fromLib(move: LibMove): Move =
    Move(
        from = Square.entries[move.from.ordinal],
        to = Square.entries[move.to.ordinal],
        promotion = PIECES[move.promotion.ordinal]?.type,
    )

/** A chesslib board set up from a FEN that [tidyFen] has already checked. */
private fun boardOf(tidyFen: String): Board {
    val board = Board()
    board.loadFromFen(tidyFen)
    return board
}

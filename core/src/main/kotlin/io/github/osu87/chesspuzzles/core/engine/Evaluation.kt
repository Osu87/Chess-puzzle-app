package io.github.osu87.chesspuzzles.core.engine

import io.github.osu87.chesspuzzles.core.chess.Color
import io.github.osu87.chesspuzzles.core.chess.Position
import kotlin.math.abs
import kotlin.math.exp

/**
 * How good a position is, always from **White's** point of view (UCI scores are from the side to
 * move's; [of] turns them round).
 *
 * [text] is what to print (`+0.3`, `-1.2`, `#3`, `-#2`, `1-0`, `½-½`) and [bar] the share of an
 * evaluation bar that is White's, from 0.0 (Black winning) to 1.0 (White winning).
 */
sealed interface Evaluation {
    val text: String
    val bar: Double

    /** [centipawns] hundredths of a pawn; positive is good for White. */
    data class Centipawns(val centipawns: Int) : Evaluation {
        /** Pawns with one decimal, rounded half away from zero: `+0.3`, `-1.2`, `0.0`. */
        override val text: String
            get() {
                val tenths = (abs(centipawns) + 5) / 10
                val sign = when {
                    tenths == 0 -> ""
                    centipawns > 0 -> "+"
                    else -> "-"
                }
                return "$sign${tenths / 10}.${tenths % 10}"
            }

        /**
         * Lichess's winning-chances curve: 0.5 at equality, about 0.68 at +2 and 0.86 at +5.
         */
        override val bar: Double get() = 1.0 / (1.0 + exp(-WINNING_CHANCES_FACTOR * centipawns))
    }

    /**
     * A forced mate in [moves] moves: positive when White mates (`#3`), negative when Black does
     * (`-#2`). Never 0: a position that is already mate is [Checkmate].
     */
    data class MateIn(val moves: Int) : Evaluation {
        init { require(moves != 0) { "Mate in 0 is Checkmate" } }

        override val text: String get() = if (moves > 0) "#$moves" else "-#${-moves}"
        override val bar: Double get() = if (moves > 0) 1.0 else 0.0
    }

    /**
     * The game is over: the side to move is checkmated and [winner] has won. [text] is the result,
     * `1-0` or `0-1`; the board should say "Checkmate".
     */
    data class Checkmate(val winner: Color) : Evaluation {
        override val text: String get() = if (winner == Color.WHITE) "1-0" else "0-1"
        override val bar: Double get() = if (winner == Color.WHITE) 1.0 else 0.0
    }

    /** The game is over: the side to move has no legal move but is not in check. The board should say "Stalemate". */
    object Stalemate : Evaluation {
        override val text: String get() = "½-½"
        override val bar: Double get() = 0.5
        override fun toString(): String = "Stalemate"
    }

    companion object {
        /** The factor in Lichess's `winningChances` (`2 / (1 + exp(-k * cp)) - 1`). */
        const val WINNING_CHANCES_FACTOR: Double = 0.00368208

        /**
         * [score], which the engine gave from [position]'s side to move, from White's point of view.
         *
         * A position that is checkmate or stalemate gives [Checkmate] or [Stalemate] whatever the
         * score (Stockfish answers those with `score mate 0` and `score cp 0`).
         */
        fun of(score: UciScore, position: Position): Evaluation {
            if (position.isCheckmate) return Checkmate(position.sideToMove.opposite)
            if (position.isStalemate) return Stalemate
            val sign = if (position.sideToMove == Color.WHITE) 1 else -1
            return when (score) {
                is UciScore.Centipawns -> Centipawns(score.value * sign)
                // Not expected for a position with legal moves, but mate 0 means the side to move lost.
                is UciScore.Mate ->
                    if (score.moves == 0) Checkmate(position.sideToMove.opposite) else MateIn(score.moves * sign)
            }
        }
    }
}

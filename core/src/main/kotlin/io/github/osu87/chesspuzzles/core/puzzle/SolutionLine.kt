package io.github.osu87.chesspuzzles.core.puzzle

import io.github.osu87.chesspuzzles.core.chess.Color
import io.github.osu87.chesspuzzles.core.chess.Move
import io.github.osu87.chesspuzzles.core.chess.Position
import io.github.osu87.chesspuzzles.core.chess.sanAndNext
import io.github.osu87.chesspuzzles.core.model.Puzzle
import java.util.Collections

/**
 * A puzzle's stored line played out: every move and every position along it, for stepping through
 * on the analysis screen. Get one with [SolutionLine.of].
 *
 * @property moves The stored moves. `moves[0]` is the opponent's first move; after it the solver
 *   and the opponent alternate, and the solver makes the last move.
 * @property positions One position more than [moves]: `positions[0]` is the stored position, before
 *   the opponent's first move, and `positions[i + 1]` is the position after `moves[i]`. So
 *   `positions[1]` is what the solver first sees.
 * @property sans Each move in standard algebraic notation, such as `Qxf7#`; same size as [moves].
 */
class SolutionLine private constructor(
    val moves: List<Move>,
    val positions: List<Position>,
    val sans: List<String>,
) {
    /** The side that solves the puzzle: the side that does *not* move first. */
    val solverColor: Color get() = positions[0].sideToMove.opposite

    companion object {
        /**
         * Plays out [puzzle]'s stored moves from its stored position.
         *
         * @throws IllegalArgumentException if the puzzle cannot be played: its FEN is not a
         *   position, a move is not in UCI form or not legal when its turn comes, or the number of
         *   moves is not even and at least 2 (the opponent moves first and the solver last).
         */
        fun of(puzzle: Puzzle): SolutionLine {
            val count = puzzle.moves.size
            require(count >= 2 && count % 2 == 0) {
                "Puzzle ${puzzle.id} has $count moves; it needs an even number, at least 2"
            }

            val moves = ArrayList<Move>(count)
            val positions = ArrayList<Position>(count + 1)
            val sans = ArrayList<String>(count)
            try {
                var position = Position.fromFen(puzzle.fen)
                positions += position
                for (uci in puzzle.moves) {
                    val move = Move.fromUci(uci)
                    val (san, next) = sanAndNext(position, move)
                    position = next
                    moves += move
                    sans += san
                    positions += position
                }
            } catch (e: IllegalArgumentException) {
                throw IllegalArgumentException("Puzzle ${puzzle.id} cannot be played: ${e.message}", e)
            }
            return SolutionLine(
                Collections.unmodifiableList(moves),
                Collections.unmodifiableList(positions),
                Collections.unmodifiableList(sans),
            )
        }
    }
}

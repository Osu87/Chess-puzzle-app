package io.github.osu87.chesspuzzles.core.engine

import io.github.osu87.chesspuzzles.core.chess.Color
import io.github.osu87.chesspuzzles.core.chess.Move
import io.github.osu87.chesspuzzles.core.chess.Position

/**
 * One line of the engine's analysis (one MultiPV entry), ready for the screen.
 *
 * @property rank 1 for the best line, 2 for the second best and so on (UCI `multipv`).
 * @property evaluation From White's point of view.
 * @property bound [ScoreBound.EXACT] unless the engine only knows a bound at this depth yet.
 * @property moves The principal variation, cut before the first move that is not legal (so it can
 *   be played on the board move by move). Empty for checkmate or stalemate.
 * @property san [moves] as numbered SAN from [Position.sanText]: `12. Nf3 Nc6 13. Bb5+`.
 * @property wdl Win/draw/loss per mille from White's point of view, when `UCI_ShowWDL` is on.
 */
data class AnalysisLine(
    val rank: Int,
    val depth: Int,
    val evaluation: Evaluation,
    val bound: ScoreBound,
    val moves: List<Move>,
    val san: String,
    val wdl: Wdl?,
) {
    companion object {
        /**
         * The line an `info` line describes for [position], or null when the info has no score
         * (such as `info depth 12 currmove e2e4 currmovenumber 1`).
         */
        fun of(info: UciMessage.Info, position: Position): AnalysisLine? {
            val score = info.score ?: return null
            val moves = legalPrefix(position, info.pv)
            val whiteWdl = info.wdl?.let { if (position.sideToMove == Color.WHITE) it else it.flipped() }
            return AnalysisLine(
                rank = info.multiPv ?: 1,
                depth = info.depth ?: 0,
                evaluation = Evaluation.of(score, position),
                bound = score.bound,
                moves = moves,
                san = position.sanText(moves),
                wdl = whiteWdl,
            )
        }

        /** The longest start of [moves] that can be played from [position]. */
        fun legalPrefix(position: Position, moves: List<Move>): List<Move> {
            var current = position
            val legal = ArrayList<Move>(moves.size)
            for (move in moves) {
                current = current.playOrNull(move) ?: break
                legal += move
            }
            return legal
        }
    }
}

/**
 * Everything the engine has said so far about [position] in one search.
 *
 * @property lines The MultiPV lines, best first. Each keeps the depth it was last reported at, so
 *   during a search line 2 can be a depth behind line 1. Empty until the first scored `info`.
 * @property depth The depth of the best line (0 for checkmate or stalemate).
 * @property bestMove Set only in the final analysis ([EngineEvent.Finished]), from the `bestmove`
 *   line; null when there is no legal move.
 */
data class Analysis(
    val position: Position,
    val lines: List<AnalysisLine>,
    val selDepth: Int?,
    val nodes: Long?,
    val nps: Long?,
    val timeMs: Long?,
    val bestMove: Move? = null,
) {
    /** The best line, or null before the first scored `info`. */
    val best: AnalysisLine? get() = lines.firstOrNull()

    /** The evaluation of the best line, from White's point of view. */
    val evaluation: Evaluation? get() = best?.evaluation

    val depth: Int get() = best?.depth ?: 0
}

package io.github.osu87.chesspuzzles.ui.analysis

import io.github.osu87.chesspuzzles.core.chess.Move
import io.github.osu87.chesspuzzles.core.chess.Position
import io.github.osu87.chesspuzzles.core.puzzle.SolutionLine

/**
 * Where the analysis board is: on the puzzle's line or on the player's own side line.
 *
 * @property index On the puzzle's line, the index into [AnalysisMoves.line]'s positions (0 is the
 *   stored position, before the opponent's first move). On the side line, the index of the side
 *   move just played (0 is the first one).
 */
data class AnalysisCursor(val onSideLine: Boolean, val index: Int) {
    companion object {
        fun mainLine(index: Int) = AnalysisCursor(onSideLine = false, index = index)
        fun sideLine(index: Int) = AnalysisCursor(onSideLine = true, index = index)
    }
}

/** One move of the player's side line and the position after it. */
data class SideMove(val move: Move, val san: String, val after: Position)

/**
 * The player's own moves, starting from the puzzle line's position [branch].
 */
data class SideLine(val branch: Int, val moves: List<SideMove>) {
    init { require(moves.isNotEmpty()) { "A side line has at least one move" } }
}

/**
 * The moves of the analysis board: the puzzle's [line], at most one [sideLine] of the player's own
 * moves branching off it, and the [cursor]. Immutable: every step returns a new value.
 *
 * Playing a move that is the next move of the line the cursor is on just steps forward; any other
 * move starts or extends the side line (cutting it after the cursor, as on Lichess). Stepping
 * forward from the side line's branch point goes into the side line while there is one;
 * [backToLine] drops it and returns to the branch point.
 */
data class AnalysisMoves(
    val line: SolutionLine,
    val sideLine: SideLine? = null,
    val cursor: AnalysisCursor = AnalysisCursor.mainLine(1),
) {
    /** The position the cursor is on. */
    val position: Position
        get() = if (cursor.onSideLine) sideLine!!.moves[cursor.index].after else line.positions[cursor.index]

    /** The move that led to [position], or null at the very start. */
    val lastMove: Move?
        get() = when {
            cursor.onSideLine -> sideLine!!.moves[cursor.index].move
            cursor.index == 0 -> null
            else -> line.moves[cursor.index - 1]
        }

    val canGoBack: Boolean get() = cursor.onSideLine || cursor.index > 0

    val canGoForward: Boolean
        get() = when {
            cursor.onSideLine -> cursor.index + 1 < sideLine!!.moves.size
            sideLine != null && sideLine.branch == cursor.index -> true
            else -> cursor.index < line.moves.size
        }

    fun back(): AnalysisMoves = when {
        cursor.onSideLine && cursor.index == 0 -> copy(cursor = AnalysisCursor.mainLine(sideLine!!.branch))
        cursor.onSideLine -> copy(cursor = AnalysisCursor.sideLine(cursor.index - 1))
        cursor.index > 0 -> copy(cursor = AnalysisCursor.mainLine(cursor.index - 1))
        else -> this
    }

    fun forward(): AnalysisMoves = when {
        !canGoForward -> this
        cursor.onSideLine -> copy(cursor = AnalysisCursor.sideLine(cursor.index + 1))
        sideLine != null && sideLine.branch == cursor.index -> copy(cursor = AnalysisCursor.sideLine(0))
        else -> copy(cursor = AnalysisCursor.mainLine(cursor.index + 1))
    }

    /** To the stored position, before the opponent's first move. */
    fun first(): AnalysisMoves = copy(cursor = AnalysisCursor.mainLine(0))

    /** To the end of the line the cursor is on. */
    fun last(): AnalysisMoves = if (cursor.onSideLine) {
        copy(cursor = AnalysisCursor.sideLine(sideLine!!.moves.size - 1))
    } else {
        copy(cursor = AnalysisCursor.mainLine(line.moves.size))
    }

    /** To [cursor], if it exists. */
    fun goTo(cursor: AnalysisCursor): AnalysisMoves {
        val valid = if (cursor.onSideLine) {
            sideLine != null && cursor.index in sideLine.moves.indices
        } else {
            cursor.index in line.positions.indices
        }
        return if (valid) copy(cursor = cursor) else this
    }

    /** Drops the side line and goes to the point where it left the puzzle's line. */
    fun backToLine(): AnalysisMoves {
        val side = sideLine ?: return this
        val index = if (cursor.onSideLine) side.branch else cursor.index
        return AnalysisMoves(line, null, AnalysisCursor.mainLine(index))
    }

    /** Plays [move] from [position]; returns this unchanged if it is not legal there. */
    fun play(move: Move): AnalysisMoves {
        val here = position
        if (!here.isLegal(move)) return this
        val side = sideLine
        if (!cursor.onSideLine) {
            val i = cursor.index
            // The puzzle's next move just steps along it; a side line stays where it is.
            if (i < line.moves.size && line.moves[i] == move) return copy(cursor = AnalysisCursor.mainLine(i + 1))
            if (side != null && side.branch == i && side.moves[0].move == move) {
                return copy(cursor = AnalysisCursor.sideLine(0))
            }
            return copy(sideLine = SideLine(i, listOf(sideMove(here, move))), cursor = AnalysisCursor.sideLine(0))
        }
        val moves = side!!.moves
        val j = cursor.index
        if (j + 1 < moves.size && moves[j + 1].move == move) return copy(cursor = AnalysisCursor.sideLine(j + 1))
        val kept = moves.subList(0, j + 1) + sideMove(here, move)
        return copy(sideLine = SideLine(side.branch, kept), cursor = AnalysisCursor.sideLine(j + 1))
    }

    private fun sideMove(from: Position, move: Move) = SideMove(move, from.san(move), from.play(move))
}

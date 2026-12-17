package io.github.osu87.chesspuzzles.ui.puzzle

import io.github.osu87.chesspuzzles.core.model.Puzzle
import io.github.osu87.chesspuzzles.core.model.PuzzleAttempt
import io.github.osu87.chesspuzzles.core.puzzle.SolutionLine
import io.github.osu87.chesspuzzles.data.progress.AttemptHistory

/**
 * Where "Previous puzzle" finds earlier puzzles: the attempt history (`ProgressRepository`) and the
 * puzzles themselves. Reads only: looking back never writes anything.
 *
 * @property puzzle The puzzle with this id, or null when it is not on the phone (its pack was
 *   deleted, or not downloaded again after a restore). Reads the disk: called off the main thread.
 */
class LookBackSource(
    val history: AttemptHistory,
    val puzzle: suspend (id: String) -> Puzzle?,
)

/** An earlier attempt that can be shown: its puzzle is on the phone and can be played out. */
internal class EarlierPuzzle(val attempt: PuzzleAttempt, val puzzle: Puzzle, val line: SolutionLine) {

    companion object {
        /**
         * The attempt [stepsBack] places back from the newest (leaving out [excludingAttemptId]),
         * or null when there is none, or its puzzle is not on the phone or can't be played out.
         */
        suspend fun load(source: LookBackSource, stepsBack: Int, excludingAttemptId: Long?): EarlierPuzzle? {
            val attempt = source.history.attemptBack(stepsBack, excludingAttemptId) ?: return null
            val puzzle = source.puzzle(attempt.puzzleId) ?: return null
            val line = runCatching { SolutionLine.of(puzzle) }.getOrNull() ?: return null
            return EarlierPuzzle(attempt, puzzle, line)
        }
    }
}

/**
 * What the puzzle screen shows of an earlier puzzle opened with "Previous puzzle".
 *
 * @property attempt The attempt as it was stored: its result, tries, hint and solution.
 * @property stepsBack How far back it is: 0 for the puzzle done just before the one left on screen.
 * @property moveIndex Which position of the puzzle's stored line is on the board: 0 is the stored
 *   position, before the opponent's first move; [moveCount] (where it opens) is the end.
 * @property moveCount How many moves the stored line has, the opponent's first move included.
 */
data class LookBackView(
    val attempt: PuzzleAttempt,
    val stepsBack: Int,
    val moveIndex: Int,
    val moveCount: Int,
) {
    val canStepBack: Boolean get() = moveIndex > 0
    val canStepForward: Boolean get() = moveIndex < moveCount
}

package io.github.osu87.chesspuzzles.data.puzzles

import io.github.osu87.chesspuzzles.core.model.Puzzle
import io.github.osu87.chesspuzzles.core.picker.PuzzlePicker
import io.github.osu87.chesspuzzles.core.puzzle.PuzzleSession
import io.github.osu87.chesspuzzles.data.progress.PlayerProgress
import kotlin.random.Random

/** Hands the puzzle screen its next puzzle. */
fun interface PuzzleSupplier {

    /** The next puzzle to solve, or null when there is none left. Reads the disk: call it off the main thread. */
    suspend fun next(): Puzzle?
}

/**
 * Random unseen puzzles near the player's rating ([PuzzlePicker.pickNear]): within 100 points,
 * widening by 100 at a time once those are used up.
 *
 * Seen means: every puzzle with an attempt in the progress database, so nothing repeats across app
 * restarts, plus every puzzle handed out by this supplier ([shownThisRun]), so a puzzle skipped
 * before its result was known doesn't come back in the same app run either.
 *
 * A puzzle that cannot be played (it should never happen: every starter puzzle is checked) is
 * skipped.
 */
class RatedPuzzleSupplier(
    private val database: suspend () -> PuzzleDatabase,
    private val progress: PlayerProgress,
    private val shownThisRun: MutableSet<String> = HashSet(),
    private val random: Random = Random.Default,
) : PuzzleSupplier {

    override suspend fun next(): Puzzle? {
        val db = database()
        val picker = PuzzlePicker(db, random)
        val rating = progress.currentRating().rating
        val seen = progress.seenPuzzleIds()
        while (true) {
            val id = synchronized(shownThisRun) { picker.pickNear(rating, seen + shownThisRun) } ?: return null
            synchronized(shownThisRun) { shownThisRun += id }
            val puzzle = db.puzzle(id) ?: continue
            if (runCatching { PuzzleSession(puzzle) }.isSuccess) return puzzle
        }
    }
}

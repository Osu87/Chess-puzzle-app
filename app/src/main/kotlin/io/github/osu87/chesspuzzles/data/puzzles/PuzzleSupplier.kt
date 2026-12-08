package io.github.osu87.chesspuzzles.data.puzzles

import io.github.osu87.chesspuzzles.core.model.Puzzle
import io.github.osu87.chesspuzzles.core.picker.PuzzlePicker
import io.github.osu87.chesspuzzles.core.puzzle.PuzzleSession
import kotlin.random.Random

/** Hands the puzzle screen its next puzzle. */
fun interface PuzzleSupplier {

    /** The next puzzle to solve, or null when there is none left. Reads the disk: call it off the main thread. */
    suspend fun next(): Puzzle?
}

/**
 * Random puzzles rated in [ratings] (widening only once all of them have been seen), none of them
 * twice while [seen] lives. Until the rating system exists (v0.2.0) this is how puzzles are picked,
 * with [STARTER_RANGE] and a [seen] set that lasts for the app run.
 *
 * A puzzle that cannot be played (it should never happen: every starter puzzle is checked) is
 * skipped.
 */
class RangePuzzleSupplier(
    private val database: suspend () -> PuzzleDatabase,
    private val ratings: IntRange = STARTER_RANGE,
    private val seen: MutableSet<String>,
    private val random: Random = Random.Default,
) : PuzzleSupplier {

    override suspend fun next(): Puzzle? {
        val db = database()
        val picker = PuzzlePicker(db, random)
        while (true) {
            val id = synchronized(seen) { picker.pickInRange(ratings, seen.toSet()) } ?: return null
            synchronized(seen) { seen += id }
            val puzzle = db.puzzle(id) ?: continue
            if (runCatching { PuzzleSession(puzzle) }.isSuccess) return puzzle
        }
    }

    companion object {
        /** Before ratings exist: puzzles rated 1,400–1,600. */
        val STARTER_RANGE = 1400..1600
    }
}

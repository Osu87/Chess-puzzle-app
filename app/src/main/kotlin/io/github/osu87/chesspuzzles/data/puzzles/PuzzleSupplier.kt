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
 * widening by 100 at a time once those are used up. With a [tag], only puzzles that carry that
 * theme or opening (picked through [PuzzleDatabase.source], so the tag's kind counts too).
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
    private val tag: PracticeTag? = null,
) : PuzzleSupplier {

    override suspend fun next(): Puzzle? {
        val db = database()
        val picker = PuzzlePicker(if (tag == null) db else db.source(tag.kind), random)
        val rating = progress.currentRating().rating
        val seen = progress.seenPuzzleIds()
        while (true) {
            val id = synchronized(shownThisRun) { picker.pickNear(rating, seen + shownThisRun, tag?.name) } ?: return null
            synchronized(shownThisRun) { shownThisRun += id }
            val puzzle = db.puzzle(id) ?: continue
            if (runCatching { PuzzleSession(puzzle) }.isSuccess) return puzzle
        }
    }
}

/**
 * The puzzles on the review list, oldest failure first, each at most once per supplier (so one
 * failed again in this review session doesn't come straight back; it stays on the list for next
 * time). The list is read afresh for every puzzle, so one solved meanwhile is gone.
 *
 * @param reviewIds The review list's puzzle ids, oldest failure first.
 * @param startWith A puzzle on the list to give first (the entry the player opened), or null to
 *   start with the oldest.
 * @param enabled Whether reviews are on. While they are off this gives nothing.
 */
class ReviewPuzzleSupplier(
    private val database: suspend () -> PuzzleDatabase,
    private val reviewIds: suspend () -> List<String>,
    private val startWith: String? = null,
    private val enabled: suspend () -> Boolean = { true },
) : PuzzleSupplier {

    private val shown = HashSet<String>()

    override suspend fun next(): Puzzle? {
        if (!enabled()) return null
        val db = database()
        val waiting = reviewIds().filterNot { it in shown }
        val order = if (startWith != null && startWith in waiting) listOf(startWith) + (waiting - startWith) else waiting
        for (id in order) {
            shown += id
            val puzzle = db.puzzle(id) ?: continue
            if (runCatching { PuzzleSession(puzzle) }.isSuccess) return puzzle
        }
        return null
    }
}

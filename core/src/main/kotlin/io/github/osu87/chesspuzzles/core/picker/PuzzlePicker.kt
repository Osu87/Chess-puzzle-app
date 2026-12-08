package io.github.osu87.chesspuzzles.core.picker

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.random.Random

/**
 * Chooses the next puzzle: a random one the player has not seen, rated near the player's rating.
 *
 * The rule: look among the puzzles rated within [ratingWindow] (100) of the player's rating. Only
 * when the player has seen every one of them, widen the range by [widenStep] (100) on both sides,
 * and so on. With a theme or opening tag the same rule applies among the puzzles with that tag.
 * The answer is `null` only when the player has seen every puzzle (with that tag) at any rating.
 *
 * A normal pick costs two small queries ([PuzzleSource.ratingBounds] and
 * [PuzzleSource.randomIds]). Lists of ids are only read when that sample holds nothing new, which
 * means the player has seen nearly everything in the range. The queries run on the calling thread,
 * so call the picker off the main thread.
 *
 * ```
 * val picker = PuzzlePicker(puzzleDatabase)
 * val next = picker.pickNear(player.rating, seenIds)                    // a normal puzzle
 * val fork = picker.pickNear(player.rating, seenIds, tag = "fork")      // practising a theme
 * val any = picker.pickInRange(1400..1600, seenIds)                     // before ratings exist
 * ```
 *
 * `seen` is the set of puzzle ids the player must not get again: every puzzle with an attempt, of
 * any origin, plus any the app has shown and doesn't want to repeat (for example the puzzle on
 * screen now). Keep it in memory; tens of thousands of ids are fine.
 *
 * @param source The puzzle database.
 * @param random Where the randomness of the final choice comes from. Pass a seeded [Random] in
 *   tests. (Which ids [PuzzleSource.randomIds] returns is up to the source.)
 * @param ratingWindow How far from the player's rating a puzzle may be before any widening.
 * @param widenStep How much the range grows on each side when it is used up.
 * @param sampleSize How many random ids to ask the source for at a time.
 */
class PuzzlePicker(
    private val source: PuzzleSource,
    private val random: Random = Random.Default,
    private val ratingWindow: Int = RATING_WINDOW,
    private val widenStep: Int = WIDEN_STEP,
    private val sampleSize: Int = SAMPLE_SIZE,
) {
    init {
        require(ratingWindow >= 0) { "ratingWindow must not be negative, was $ratingWindow" }
        require(widenStep > 0) { "widenStep must be positive, was $widenStep" }
        require(sampleSize > 0) { "sampleSize must be positive, was $sampleSize" }
    }

    /**
     * A random unseen puzzle rated within [ratingWindow] of [playerRating] (rounded to a whole
     * number first), widening as described on the class.
     *
     * @param seen Ids the player must not get again.
     * @param tag A theme or opening tag to practise, or `null` for any puzzle.
     * @return The puzzle id, or `null` when no unseen puzzle (with [tag]) is left at any rating.
     */
    fun pickNear(playerRating: Double, seen: Set<String>, tag: String? = null): String? {
        require(playerRating.isFinite()) { "playerRating must be a finite number, was $playerRating" }
        val centre = playerRating.coerceIn(-MAX_RATING, MAX_RATING).roundToLong()
        return pick(centre - ratingWindow, centre + ratingWindow, seen, tag)
    }

    /**
     * A random unseen puzzle rated in [ratings] (inclusive), for picking without a player rating:
     * `pickInRange(1400..1600, seen)`. When every puzzle in the range has been seen, the range
     * widens by [widenStep] on both sides, exactly as in [pickNear].
     *
     * @return The puzzle id, or `null` when no unseen puzzle (with [tag]) is left at any rating.
     */
    fun pickInRange(ratings: IntRange, seen: Set<String>, tag: String? = null): String? {
        require(!ratings.isEmpty()) { "ratings must not be empty, was $ratings" }
        return pick(ratings.first.toLong(), ratings.last.toLong(), seen, tag)
    }

    private fun pick(startLow: Long, startHigh: Long, seen: Set<String>, tag: String?): String? {
        val bounds = source.ratingBounds(tag)
        if (bounds == null || bounds.isEmpty()) return null

        var low = startLow
        var high = startHigh

        // If no puzzle exists anywhere in the starting range, widening step by step finds nothing
        // until the range reaches the nearest puzzle. Take those steps in one go.
        val gap = max(bounds.first - high, low - bounds.last)
        if (gap > 0) {
            val steps = (gap + widenStep - 1) / widenStep
            low -= steps * widenStep
            high += steps * widenStep
        }

        // The part of the range already shown to hold no unseen puzzle.
        var checked: IntRange? = null
        while (true) {
            val current = max(low, bounds.first.toLong()).toInt()..min(high, bounds.last.toLong()).toInt()

            // The usual case: a few random puzzles from the range, at least one of them new.
            choose(source.randomIds(current, tag, sampleSize), seen)?.let { return it }

            // Nothing new in the sample, so look at every puzzle, but only where that has not been
            // done yet: an earlier, narrower range was checked in full before it was widened.
            val unchecked = current.without(checked).flatMap { source.allIds(it, tag) }
            choose(unchecked, seen)?.let { return it }

            if (low <= bounds.first && high >= bounds.last) return null
            checked = current
            low -= widenStep
            high += widenStep
        }
    }

    /** A random unseen id from [ids], or `null` when all of them have been seen. */
    private fun choose(ids: List<String>, seen: Set<String>): String? {
        val unseen = ids.filterNot { it in seen }
        if (unseen.isEmpty()) return null
        // Sorted, so that the choice depends on the ids and on [random], not on the source's order.
        return unseen.distinct().sorted().let { it[random.nextInt(it.size)] }
    }

    /** This range minus [inner], which lies inside it: the strips below and above [inner]. */
    private fun IntRange.without(inner: IntRange?): List<IntRange> {
        if (inner == null) return listOf(this)
        val below = if (first < inner.first) first..(inner.first - 1) else IntRange.EMPTY
        val above = if (inner.last < last) (inner.last + 1)..last else IntRange.EMPTY
        return listOf(below, above).filterNot { it.isEmpty() }
    }

    companion object {
        /** Decided: puzzles are picked within 100 rating points of the player's rating. */
        const val RATING_WINDOW = 100

        /** Decided: when a range is used up it widens by 100 points on each side. */
        const val WIDEN_STEP = 100

        /** How many random ids are asked for at a time. */
        const val SAMPLE_SIZE = 32

        /** Player ratings beyond this are treated as this, to keep the arithmetic safe. */
        private const val MAX_RATING = 1_000_000.0
    }
}

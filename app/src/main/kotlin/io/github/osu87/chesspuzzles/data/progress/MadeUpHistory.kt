package io.github.osu87.chesspuzzles.data.progress

import io.github.osu87.chesspuzzles.core.model.Puzzle
import io.github.osu87.chesspuzzles.core.model.PuzzleAttempt
import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin
import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import java.time.Instant
import java.time.ZoneId
import kotlin.math.pow
import kotlin.random.Random

/**
 * Debug builds only: a made-up but believable history, so the statistics screen can be checked
 * with months of data on an emulator. Settings offers it in debug builds; release builds never
 * call it.
 *
 * The history is built the way real play would build it: every attempt goes through
 * [AttemptRecording], so the stored ratings follow Glicko-2 and the history explains the rating.
 */
object MadeUpHistory {

    /** A made-up history and the rating it ends on. */
    data class Result(val attempts: List<PuzzleAttempt>, val rating: PlayerRating)

    /** Themes the made-up player is better or worse at, in rating points. */
    private val SKILL_BY_THEME = mapOf(
        "fork" to 250, "mateIn1" to 300, "mateIn2" to 150, "hangingPiece" to 200, "short" to 50,
        "endgame" to -200, "rookEndgame" to -300, "pawnEndgame" to -250, "defensiveMove" to -250,
        "quietMove" to -200, "deflection" to -150, "long" to -150, "veryLong" to -250,
    )

    /**
     * About [count] attempts spread over the [days] days up to [endEpochMs] in [zone], with a few
     * days off, about 10% review puzzles of earlier failures and some theme practice.
     *
     * @param pick A puzzle near the given rating that hasn't been used yet, or null if none.
     */
    fun generate(
        count: Int,
        days: Int,
        endEpochMs: Long,
        zone: ZoneId,
        random: Random,
        pick: (rating: Int) -> Puzzle?,
    ): Result {
        val end = Instant.ofEpochMilli(endEpochMs).atZone(zone)
        val today = end.toLocalDate()
        // Times first, so they come out in order: a random number per active day, today included.
        val times = ArrayList<Long>()
        val perDay = count.toDouble() / days
        for (back in days - 1 downTo 0) {
            val day = today.minusDays(back.toLong())
            val active = back == 0 || random.nextDouble() < 0.8
            if (!active) continue
            val n = if (back == 0) 3 else random.nextInt(0, (perDay * 2.5).toInt().coerceAtLeast(2) + 1)
            val start = day.atTime(8, 0).atZone(zone).toInstant().toEpochMilli()
            val latest = if (back == 0) endEpochMs - 60_000 else day.atTime(23, 30).atZone(zone).toInstant().toEpochMilli()
            if (latest <= start) continue
            repeat(n) { times.add(random.nextLong(start, latest)) }
        }
        times.sort()

        var rating = PlayerRating.NEW_PLAYER
        val attempts = ArrayList<PuzzleAttempt>()
        val failed = ArrayList<Puzzle>()
        for ((index, at) in times.withIndex()) {
            val strength = 1450 + 350.0 * index / times.size
            val review = failed.isNotEmpty() && random.nextDouble() < 0.1
            val puzzle = if (review) failed.removeAt(random.nextInt(failed.size)) else pick(rating.rating.toInt()) ?: break
            val origin = when {
                review -> PuzzleOrigin.REVIEW
                random.nextDouble() < 0.15 && puzzle.themes.isNotEmpty() -> PuzzleOrigin.THEME
                else -> PuzzleOrigin.RATED
            }
            val skill = strength + puzzle.themes.sumOf { SKILL_BY_THEME[it] ?: 0 } + if (review) 200 else 0
            val winChance = 1 / (1 + 10.0.pow((puzzle.rating - skill) / 400))
            val roll = random.nextDouble()
            val result = when {
                roll < winChance -> PuzzleResult.WIN
                roll < winChance + (1 - winChance) * 0.2 -> PuzzleResult.DRAW
                else -> PuzzleResult.LOSS
            }
            val solutionShown = result == PuzzleResult.LOSS && random.nextDouble() < 0.3
            val decided = DecidedResult(
                puzzle = puzzle,
                result = result,
                tries = if (result == PuzzleResult.LOSS) random.nextInt(2, 5) else 1,
                hintUsed = result == PuzzleResult.DRAW,
                solutionShown = solutionShown,
                origin = origin,
                originTag = if (origin == PuzzleOrigin.THEME) puzzle.themes.first() else null,
                atEpochMs = at,
            )
            rating = AttemptRecording.ratingAfter(rating, decided)
            attempts.add(AttemptRecording.attempt(decided, rating))
            if (result == PuzzleResult.LOSS) failed.add(puzzle)
        }
        return Result(attempts, rating)
    }
}

package io.github.osu87.chesspuzzles.data.progress

import io.github.osu87.chesspuzzles.core.model.PuzzleAttempt
import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin
import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import java.time.LocalDateTime
import java.time.ZoneId

val STOCKHOLM: ZoneId = ZoneId.of("Europe/Stockholm")

/** The Unix time in milliseconds of a wall-clock time such as `2026-12-08T10:00` in [zone]. */
fun localTime(dateTime: String, zone: ZoneId = STOCKHOLM): Long =
    LocalDateTime.parse(dateTime).atZone(zone).toInstant().toEpochMilli()

private var nextPuzzle = 0

/** A made-up attempt for tests: only what a test cares about needs to be given. */
fun madeUpAttempt(
    at: Long,
    result: PuzzleResult = PuzzleResult.WIN,
    origin: PuzzleOrigin = PuzzleOrigin.RATED,
    themes: List<String> = emptyList(),
    tries: Int = if (result == PuzzleResult.LOSS) 2 else 1,
    ratingAfter: Double = 1500.0,
    puzzleId: String = "made${nextPuzzle++}",
) = PuzzleAttempt(
    puzzleId = puzzleId,
    completedAtEpochMs = at,
    tries = tries,
    result = result,
    hintUsed = result == PuzzleResult.DRAW,
    solutionShown = false,
    origin = origin,
    originTag = null,
    puzzleRating = 1500,
    puzzleRatingDeviation = 80,
    themes = themes,
    openingTags = emptyList(),
    playerRatingAfter = ratingAfter,
    playerDeviationAfter = 100.0,
    playerVolatilityAfter = 0.06,
)

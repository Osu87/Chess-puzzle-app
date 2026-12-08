package io.github.osu87.chesspuzzles.core.stats

import io.github.osu87.chesspuzzles.core.model.PuzzleAttempt
import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin
import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

internal val STOCKHOLM: ZoneId = ZoneId.of("Europe/Stockholm")
internal val UTC: ZoneId = ZoneId.of("UTC")
internal val NEW_YORK: ZoneId = ZoneId.of("America/New_York")
internal val AUCKLAND: ZoneId = ZoneId.of("Pacific/Auckland")

/** The Unix time in milliseconds of a wall-clock time such as `2026-12-08T10:00` in [zone]. */
internal fun localTime(dateTime: String, zone: ZoneId = STOCKHOLM): Long =
    LocalDateTime.parse(dateTime).atZone(zone).toInstant().toEpochMilli()

/** The Unix time in milliseconds of an instant such as `2026-12-08T23:30:00Z`. */
internal fun instant(text: String): Long = Instant.parse(text).toEpochMilli()

private var nextPuzzleNumber = 0

/** A made-up attempt. Only what a test cares about needs to be given. */
internal fun attempt(
    at: Long,
    result: PuzzleResult = PuzzleResult.WIN,
    origin: PuzzleOrigin = PuzzleOrigin.RATED,
    themes: List<String> = emptyList(),
    openingTags: List<String> = emptyList(),
    tries: Int = 1,
    ratingAfter: Double = 1500.0,
    puzzleId: String = "puzzle${nextPuzzleNumber++}",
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
    openingTags = openingTags,
    playerRatingAfter = ratingAfter,
    playerDeviationAfter = 100.0,
    playerVolatilityAfter = 0.06,
)

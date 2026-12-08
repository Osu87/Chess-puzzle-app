package io.github.osu87.chesspuzzles.data.progress

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import io.github.osu87.chesspuzzles.core.model.PuzzleAttempt
import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin
import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import io.github.osu87.chesspuzzles.core.rating.PlayerRating

/**
 * The player's current rating: one row, [SINGLE_ROW]. No row means a new player
 * ([PlayerRating.NEW_PLAYER]).
 */
@Entity(tableName = "player_rating")
data class PlayerRatingEntity(
    @PrimaryKey val id: Int = SINGLE_ROW,
    val rating: Double,
    val deviation: Double,
    val volatility: Double,
) {
    fun toModel() = PlayerRating(rating, deviation, volatility)

    companion object {
        const val SINGLE_ROW = 0

        fun of(rating: PlayerRating) = PlayerRatingEntity(
            rating = rating.rating,
            deviation = rating.deviation,
            volatility = rating.volatility,
        )
    }
}

/**
 * One row per puzzle attempt: a [PuzzleAttempt] plus a row id. Enums are stored as the fixed codes
 * of [ProgressCodes] (the same words as the export file), lists as space-separated words, as in the
 * puzzle database.
 */
@Entity(
    tableName = "attempts",
    indices = [Index("puzzle_id"), Index("completed_at"), Index("origin")],
)
data class AttemptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "puzzle_id") val puzzleId: String,
    @ColumnInfo(name = "completed_at") val completedAtEpochMs: Long,
    val tries: Int,
    val result: String,
    @ColumnInfo(name = "hint_used") val hintUsed: Boolean,
    @ColumnInfo(name = "solution_shown") val solutionShown: Boolean,
    val origin: String,
    @ColumnInfo(name = "origin_tag") val originTag: String?,
    @ColumnInfo(name = "puzzle_rating") val puzzleRating: Int,
    @ColumnInfo(name = "puzzle_rating_deviation") val puzzleRatingDeviation: Int,
    val themes: String,
    @ColumnInfo(name = "opening_tags") val openingTags: String,
    @ColumnInfo(name = "player_rating_after") val playerRatingAfter: Double,
    @ColumnInfo(name = "player_deviation_after") val playerDeviationAfter: Double,
    @ColumnInfo(name = "player_volatility_after") val playerVolatilityAfter: Double,
) {
    fun toModel() = PuzzleAttempt(
        puzzleId = puzzleId,
        completedAtEpochMs = completedAtEpochMs,
        tries = tries,
        result = ProgressCodes.result(result),
        hintUsed = hintUsed,
        solutionShown = solutionShown,
        origin = ProgressCodes.origin(origin),
        originTag = originTag,
        puzzleRating = puzzleRating,
        puzzleRatingDeviation = puzzleRatingDeviation,
        themes = words(themes),
        openingTags = words(openingTags),
        playerRatingAfter = playerRatingAfter,
        playerDeviationAfter = playerDeviationAfter,
        playerVolatilityAfter = playerVolatilityAfter,
    )

    companion object {
        /** The row for [attempt]; [id] 0 lets Room choose one. */
        fun of(attempt: PuzzleAttempt, id: Long = 0) = AttemptEntity(
            id = id,
            puzzleId = attempt.puzzleId,
            completedAtEpochMs = attempt.completedAtEpochMs,
            tries = attempt.tries,
            result = ProgressCodes.code(attempt.result),
            hintUsed = attempt.hintUsed,
            solutionShown = attempt.solutionShown,
            origin = ProgressCodes.code(attempt.origin),
            originTag = attempt.originTag,
            puzzleRating = attempt.puzzleRating,
            puzzleRatingDeviation = attempt.puzzleRatingDeviation,
            themes = attempt.themes.joinToString(" "),
            openingTags = attempt.openingTags.joinToString(" "),
            playerRatingAfter = attempt.playerRatingAfter,
            playerDeviationAfter = attempt.playerDeviationAfter,
            playerVolatilityAfter = attempt.playerVolatilityAfter,
        )

        private fun words(text: String): List<String> = text.split(' ').filter { it.isNotEmpty() }
    }
}

/**
 * The words stored for each enum. Fixed, so renaming a Kotlin constant never changes the database.
 */
object ProgressCodes {
    fun code(result: PuzzleResult): String = when (result) {
        PuzzleResult.WIN -> "win"
        PuzzleResult.DRAW -> "draw"
        PuzzleResult.LOSS -> "loss"
    }

    fun code(origin: PuzzleOrigin): String = when (origin) {
        PuzzleOrigin.RATED -> "rated"
        PuzzleOrigin.THEME -> "theme"
        PuzzleOrigin.REVIEW -> "review"
    }

    fun result(code: String): PuzzleResult =
        PuzzleResult.entries.firstOrNull { code(it) == code } ?: error("unknown result code: $code")

    fun origin(code: String): PuzzleOrigin =
        PuzzleOrigin.entries.firstOrNull { code(it) == code } ?: error("unknown origin code: $code")
}

/**
 * One saved count: how many puzzles were done in one day, week or month. [kind] is a
 * [PeriodKind.code]; [period] is the period's key from `core.stats` (`2026-12-08`, `2026-W50`,
 * `2026-12`). A period without puzzles has no row.
 *
 * These rows are a saved copy of what `periodCounts` computes from the attempts: kept up to date
 * in the same transaction as every attempt write, and rebuilt from the attempts whenever
 * [CountsBasisEntity] no longer matches (see [SavedCounts]).
 */
@Entity(tableName = "period_counts", primaryKeys = ["kind", "period"])
data class PeriodCountEntity(
    val kind: String,
    val period: String,
    val puzzles: Int,
)

/**
 * What the saved counts were computed with: one row, [SINGLE_ROW]. No row (a database just
 * upgraded from version 1, say) means the counts must be rebuilt before they are used.
 *
 * @property zone The time zone id that decided where each day ended.
 * @property firstDayOfWeek A [java.time.DayOfWeek] name.
 */
@Entity(tableName = "period_counts_basis")
data class CountsBasisEntity(
    @PrimaryKey val id: Int = SINGLE_ROW,
    val zone: String,
    @ColumnInfo(name = "first_day_of_week") val firstDayOfWeek: String,
    @ColumnInfo(name = "include_reviews") val includeReviews: Boolean,
) {
    companion object {
        const val SINGLE_ROW = 0
    }
}

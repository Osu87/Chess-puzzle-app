package io.github.osu87.chesspuzzles.core.backup

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Version 1 of the progress export, exactly as it is written to the file.
//
// FROZEN: files in this version exist on people's phones and must keep loading. Never rename,
// remove or retype a field here, and never change what a value means. A change to the format is
// a new version: new classes (ExportV2...), plus an upgrade step from these in ProgressExportFormat.
// The golden file core/src/test/resources/backup/export_v1.json guards this.

@Serializable
@SerialName("export")
internal data class ExportV1(
    val format: String = ProgressExportFormat.FORMAT_NAME,
    val formatVersion: Int = 1,
    /** ISO-8601 in UTC with milliseconds, e.g. `2026-12-08T09:15:30.250Z`. */
    val exportedAt: String,
    val appVersion: String,
    val playerRating: RatingV1,
    /** App settings, name to value. Absent in a file means none. */
    val settings: Map<String, String> = emptyMap(),
    val attempts: List<AttemptV1>,
)

@Serializable
@SerialName("rating")
internal data class RatingV1(
    val rating: Double,
    val deviation: Double,
    val volatility: Double,
)

@Serializable
@SerialName("attempt")
internal data class AttemptV1(
    val puzzleId: String,
    /** ISO-8601 in UTC with milliseconds. */
    val completedAt: String,
    val result: ResultV1,
    val tries: Int,
    val hintUsed: Boolean,
    val solutionShown: Boolean,
    val origin: OriginV1,
    /** The theme or opening practised, for origin `theme`; otherwise null. */
    val originTag: String? = null,
    val puzzleRating: Int,
    val puzzleRatingDeviation: Int,
    val themes: List<String> = emptyList(),
    val openingTags: List<String> = emptyList(),
    /** The player's rating after this puzzle. */
    val ratingAfter: RatingV1,
)

@Serializable
@SerialName("result")
internal enum class ResultV1 {
    @SerialName("win") WIN,
    @SerialName("draw") DRAW,
    @SerialName("loss") LOSS,
}

@Serializable
@SerialName("origin")
internal enum class OriginV1 {
    @SerialName("rated") RATED,
    @SerialName("theme") THEME,
    @SerialName("review") REVIEW,
}

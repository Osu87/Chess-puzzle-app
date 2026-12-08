package io.github.osu87.chesspuzzles.core.backup

import io.github.osu87.chesspuzzles.core.model.PuzzleAttempt
import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin
import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import kotlinx.serialization.json.Json

/**
 * Everything the player's progress consists of, as saved to and loaded from an export file.
 * Importing replaces the app's progress with this.
 *
 * @property exportedAtEpochMs When the file was written, Unix time in milliseconds.
 * @property appVersion The version name of the app that wrote it, e.g. `0.7.0`.
 * @property playerRating The player's current rating.
 * @property attempts Every finished puzzle, in the order the app keeps them (oldest first).
 * @property settings App settings as name to value. Not part of the progress: [progressDifferences]
 *   ignores them. Empty if the app doesn't export settings.
 */
data class ProgressExport(
    val exportedAtEpochMs: Long,
    val appVersion: String,
    val playerRating: PlayerRating,
    val attempts: List<PuzzleAttempt>,
    val settings: Map<String, String> = emptyMap(),
)

/**
 * The progress export file. Version 1 looks like this (pretty-printed, fields always in this
 * order, every field always written):
 *
 * ```
 * {
 *     "format": "chess-puzzles-export",
 *     "formatVersion": 1,
 *     "exportedAt": "2026-12-08T09:15:30.250Z",
 *     "appVersion": "0.7.0",
 *     "playerRating": { "rating": 1523.4, "deviation": 61.2, "volatility": 0.0599 },
 *     "settings": { "boardCoordinates": "true" },
 *     "attempts": [
 *         {
 *             "puzzleId": "00sHx", "completedAt": "2026-12-01T18:02:11.034Z",
 *             "result": "win", "tries": 1, "hintUsed": false, "solutionShown": false,
 *             "origin": "theme", "originTag": "fork",
 *             "puzzleRating": 1480, "puzzleRatingDeviation": 76,
 *             "themes": ["fork", "middlegame"], "openingTags": [],
 *             "ratingAfter": { "rating": 1523.4, "deviation": 61.2, "volatility": 0.0599 }
 *         }
 *     ]
 * }
 * ```
 *
 * - Times are ISO-8601 in UTC with exactly three decimals (milliseconds), so they are readable
 *   and convert to and from [PuzzleAttempt.completedAtEpochMs] without loss.
 * - `result` is `win`, `draw` or `loss`; `origin` is `rated`, `theme` or `review`
 *   (see [PuzzleResult] and [PuzzleOrigin]). `originTag` is null unless the origin is `theme`.
 * - `ratingAfter` is the player's rating after the puzzle ([PuzzleAttempt.playerRatingAfter] and
 *   the two fields after it).
 * - Numbers are written in full, so ratings come back bit for bit.
 * - Reading ignores fields it doesn't know, so a file with extra fields still loads; `settings`,
 *   `originTag`, `themes` and `openingTags` may be left out.
 * - The text is UTF-8 when saved; a byte-order mark at the start is ignored.
 *
 * A future format change becomes version 2: new frozen classes beside `ExportV1.kt` and one
 * `.then(read, upgrade)` step in [format], so version-1 files keep loading through their own reader.
 */
object ProgressExportFormat {
    /** The value of the file's `"format"` field. */
    const val FORMAT_NAME = "chess-puzzles-export"

    /** The version [encode] writes, and the newest [decode] reads. */
    const val CURRENT_VERSION = 1

    /** A suggested file name for an export written at [epochMs], e.g. `chess-puzzles-2026-12-08.json`. */
    fun suggestedFileName(epochMs: Long): String =
        "chess-puzzles-" + DateTimeFormatter.ISO_LOCAL_DATE.format(Instant.ofEpochMilli(epochMs).atOffset(ZoneOffset.UTC)) + ".json"

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    internal val format = VersionedJsonFormat.first(FORMAT_NAME, "Chess Puzzles export") { file ->
        json.decodeFromJsonElement(ExportV1.serializer(), file)
    }

    init {
        check(format.latestVersion == CURRENT_VERSION)
    }

    /**
     * The export as file text, in format version [CURRENT_VERSION].
     *
     * @throws IllegalArgumentException if a rating in an attempt is not a finite number (the
     *   app never stores one; a file can't hold it).
     */
    fun encode(export: ProgressExport): String = json.encodeToString(ExportV1.serializer(), export.toV1())

    /** Reads an export file of any version up to [CURRENT_VERSION]. Never throws. */
    fun decode(text: String): DecodeResult<ProgressExport> = format.decode(text) { it.toModel() }

    // --- Version 1 <-> the app's model ---------------------------------------------------------

    private val timeFormat = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

    internal fun formatTime(epochMs: Long): String = timeFormat.format(Instant.ofEpochMilli(epochMs))

    private fun parseTime(text: String, where: String): Long = try {
        Instant.parse(text).toEpochMilli()
    } catch (e: DateTimeParseException) {
        throw IllegalArgumentException("$where is \"$text\", which is not an ISO-8601 time such as 2026-12-08T09:15:30.250Z")
    } catch (e: ArithmeticException) {
        throw IllegalArgumentException("$where is \"$text\", which is out of range")
    }

    private fun ProgressExport.toV1() = ExportV1(
        exportedAt = formatTime(exportedAtEpochMs),
        appVersion = appVersion,
        playerRating = playerRating.toV1("playerRating"),
        settings = settings.toSortedMap(),
        attempts = attempts.mapIndexed { i, a ->
            AttemptV1(
                puzzleId = a.puzzleId,
                completedAt = formatTime(a.completedAtEpochMs),
                result = when (a.result) {
                    PuzzleResult.WIN -> ResultV1.WIN
                    PuzzleResult.DRAW -> ResultV1.DRAW
                    PuzzleResult.LOSS -> ResultV1.LOSS
                },
                tries = a.tries,
                hintUsed = a.hintUsed,
                solutionShown = a.solutionShown,
                origin = when (a.origin) {
                    PuzzleOrigin.RATED -> OriginV1.RATED
                    PuzzleOrigin.THEME -> OriginV1.THEME
                    PuzzleOrigin.REVIEW -> OriginV1.REVIEW
                },
                originTag = a.originTag,
                puzzleRating = a.puzzleRating,
                puzzleRatingDeviation = a.puzzleRatingDeviation,
                themes = a.themes,
                openingTags = a.openingTags,
                ratingAfter = RatingV1(a.playerRatingAfter, a.playerDeviationAfter, a.playerVolatilityAfter)
                    .also { it.requireFinite("attempts[$i].ratingAfter") },
            )
        },
    )

    private fun PlayerRating.toV1(where: String) =
        RatingV1(rating, deviation, volatility).also { it.requireFinite(where) }

    private fun RatingV1.requireFinite(where: String) {
        require(rating.isFinite() && deviation.isFinite() && volatility.isFinite()) {
            "$where has a number that is not finite: $this"
        }
    }

    private fun RatingV1.toModel(where: String): PlayerRating = try {
        PlayerRating(rating, deviation, volatility)
    } catch (e: IllegalArgumentException) {
        throw IllegalArgumentException("$where: ${e.message}")
    }

    private fun ExportV1.toModel() = ProgressExport(
        exportedAtEpochMs = parseTime(exportedAt, "exportedAt"),
        appVersion = appVersion,
        playerRating = playerRating.toModel("playerRating"),
        settings = settings,
        attempts = attempts.mapIndexed { i, a ->
            val where = "attempts[$i]"
            require(a.puzzleId.isNotBlank()) { "$where.puzzleId is empty" }
            require(a.tries >= 1) { "$where.tries is ${a.tries}, but it is at least 1" }
            val after = a.ratingAfter.toModel("$where.ratingAfter")
            PuzzleAttempt(
                puzzleId = a.puzzleId,
                completedAtEpochMs = parseTime(a.completedAt, "$where.completedAt"),
                tries = a.tries,
                result = when (a.result) {
                    ResultV1.WIN -> PuzzleResult.WIN
                    ResultV1.DRAW -> PuzzleResult.DRAW
                    ResultV1.LOSS -> PuzzleResult.LOSS
                },
                hintUsed = a.hintUsed,
                solutionShown = a.solutionShown,
                origin = when (a.origin) {
                    OriginV1.RATED -> PuzzleOrigin.RATED
                    OriginV1.THEME -> PuzzleOrigin.THEME
                    OriginV1.REVIEW -> PuzzleOrigin.REVIEW
                },
                originTag = a.originTag,
                puzzleRating = a.puzzleRating,
                puzzleRatingDeviation = a.puzzleRatingDeviation,
                themes = a.themes,
                openingTags = a.openingTags,
                playerRatingAfter = after.rating,
                playerDeviationAfter = after.deviation,
                playerVolatilityAfter = after.volatility,
            )
        },
    )
}

/**
 * What differs between the progress in two exports; empty if they hold the same progress, so
 * every statistic computed from them is the same. Compares the player's rating and the attempts
 * (as a collection: the same attempts in another order count as equal). Ignores when and by
 * which app version the files were written, the format version, and the settings.
 *
 * Use it to check an import: export, clear, import, export again, and compare the two exports.
 */
fun progressDifferences(a: ProgressExport, b: ProgressExport): List<String> {
    val differences = mutableListOf<String>()
    if (a.playerRating != b.playerRating) {
        differences += "player rating: ${a.playerRating} vs ${b.playerRating}"
    }
    if (a.attempts.size != b.attempts.size) {
        differences += "number of attempts: ${a.attempts.size} vs ${b.attempts.size}"
    }
    val counts = HashMap<PuzzleAttempt, Int>()
    for (attempt in a.attempts) counts.merge(attempt, 1, Int::plus)
    for (attempt in b.attempts) counts.merge(attempt, -1, Int::plus)
    val onlyInA = counts.filterValues { it > 0 }.keys
    val onlyInB = counts.filterValues { it < 0 }.keys
    if (onlyInA.isNotEmpty() || onlyInB.isNotEmpty()) {
        differences += "${onlyInA.size} different attempts only in the first, ${onlyInB.size} only in the second" +
            (onlyInA.firstOrNull()?.let { "; e.g. first has $it" } ?: "") +
            (onlyInB.firstOrNull()?.let { "; e.g. second has $it" } ?: "")
    }
    return differences
}

/** True if [a] and [b] hold the same progress; see [progressDifferences]. */
fun sameProgress(a: ProgressExport, b: ProgressExport): Boolean = progressDifferences(a, b).isEmpty()

package io.github.osu87.chesspuzzles.core.backup

import io.github.osu87.chesspuzzles.core.model.PuzzleAttempt
import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin
import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import io.github.osu87.chesspuzzles.core.rating.PlayerRating
import java.time.Instant
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.test.fail

/** A made-up history: every result, origin, hint and solution flag, with and without tags. */
internal fun madeUpHistory(size: Int, seed: Int = 7): ProgressExport {
    val random = Random(seed)
    val themes = listOf("fork", "pin", "mateIn2", "endgame", "middlegame", "short", "long", "crushing", "advantage")
    val openings = listOf(
        listOf("Sicilian_Defense", "Sicilian_Defense_Najdorf_Variation"),
        listOf("Kings_Gambit", "Kings_Gambit_Accepted"),
        listOf("French_Defense"),
    )
    var time = Instant.parse("2026-01-01T07:00:00.000Z").toEpochMilli()
    var rating = PlayerRating.NEW_PLAYER
    val attempts = List(size) { i ->
        time += random.nextLong(1, 3_600_000)
        val result = PuzzleResult.entries[i % 3]
        val origin = PuzzleOrigin.entries[(i / 3) % 3]
        if (origin != PuzzleOrigin.REVIEW) {
            rating = PlayerRating(
                rating = rating.rating + random.nextDouble(-20.0, 20.0),
                deviation = maxOf(45.0, rating.deviation * 0.97),
                volatility = 0.06 + random.nextDouble(-0.001, 0.001),
            )
        }
        PuzzleAttempt(
            puzzleId = "p" + i.toString(36).padStart(5, '0'),
            completedAtEpochMs = time,
            tries = if (result == PuzzleResult.LOSS) random.nextInt(1, 4) else 1,
            result = result,
            hintUsed = result == PuzzleResult.DRAW || (result == PuzzleResult.LOSS && i % 2 == 0),
            solutionShown = result == PuzzleResult.LOSS && i % 4 == 1,
            origin = origin,
            originTag = if (origin == PuzzleOrigin.THEME) themes[i % themes.size] else null,
            puzzleRating = random.nextInt(399, 3314),
            puzzleRatingDeviation = random.nextInt(50, 120),
            themes = themes.shuffled(random).take(random.nextInt(0, 4)),
            openingTags = if (i % 5 == 0) openings[i % openings.size] else emptyList(),
            playerRatingAfter = rating.rating,
            playerDeviationAfter = rating.deviation,
            playerVolatilityAfter = rating.volatility,
        )
    }
    return ProgressExport(
        exportedAtEpochMs = time + 1,
        appVersion = "0.7.0",
        playerRating = rating,
        attempts = attempts,
        settings = mapOf("boardCoordinates" to "true", "pieceAnimations" to "false", "note" to "Åsa's phone ♞"),
    )
}

private fun resource(path: String): String =
    ProgressExportTest::class.java.getResource(path)?.readText(Charsets.UTF_8) ?: fail("missing test resource $path")

private fun ProgressExport.encoded() = ProgressExportFormat.encode(this)

private fun decodeOk(text: String): ProgressExport {
    val result = ProgressExportFormat.decode(text)
    assertIs<DecodeResult.Success<ProgressExport>>(result, "decode failed: $result")
    return result.value
}

private inline fun <reified F : DecodeResult.Failure> assertFails(text: String): F {
    val result = ProgressExportFormat.decode(text)
    assertIs<F>(result, "expected ${F::class.simpleName}, got $result")
    return result
}

class ProgressExportTest {

    @Test
    fun `a history of a few hundred attempts round-trips exactly`() {
        val export = madeUpHistory(360)
        // Every result, every origin, hints, shown solutions, tags and no tags are all in it.
        assertEquals(PuzzleResult.entries.toSet(), export.attempts.map { it.result }.toSet())
        assertEquals(PuzzleOrigin.entries.toSet(), export.attempts.map { it.origin }.toSet())
        assertTrue(export.attempts.any { it.hintUsed } && export.attempts.any { it.solutionShown })
        assertTrue(export.attempts.any { it.openingTags.isNotEmpty() } && export.attempts.any { it.themes.isEmpty() })

        val back = decodeOk(export.encoded())
        assertEquals(export, back)
        assertTrue(sameProgress(export, back))
        assertEquals(export.encoded(), back.encoded())
    }

    @Test
    fun `the file is readable JSON with lower-case words and ISO times`() {
        val text = madeUpHistory(3).encoded()
        assertTrue(text.startsWith("{\n    \"format\": \"chess-puzzles-export\",\n    \"formatVersion\": 1,\n"), text)
        assertTrue("\"result\": \"win\"" in text && "\"result\": \"draw\"" in text && "\"result\": \"loss\"" in text)
        assertTrue("\"origin\": \"rated\"" in text)
        assertTrue(Regex("\"completedAt\": \"2026-01-01T\\d\\d:\\d\\d:\\d\\d\\.\\d{3}Z\"").containsMatchIn(text), text)
        assertTrue("\"originTag\": null" in text, "every field is written, nulls too")
    }

    @Test
    fun `fields come out in a fixed order and settings are sorted`() {
        val text = madeUpHistory(1).encoded()
        val keys = Regex("^ {4}\"(\\w+)\":", RegexOption.MULTILINE).findAll(text).map { it.groupValues[1] }.toList()
        assertEquals(listOf("format", "formatVersion", "exportedAt", "appVersion", "playerRating", "settings", "attempts"), keys)
        assertTrue(text.indexOf("\"boardCoordinates\"") < text.indexOf("\"note\"") &&
            text.indexOf("\"note\"") < text.indexOf("\"pieceAnimations\""))
    }

    @Test
    fun `the golden version 1 file keeps loading`() {
        val result = ProgressExportFormat.decode(resource("/backup/export_v1.json"))
        assertIs<DecodeResult.Success<ProgressExport>>(result, "decode failed: $result")
        assertEquals(1, result.formatVersion)
        assertEquals(GOLDEN_V1, result.value)
    }

    @Test
    fun `while version 1 is current, the encoder writes the golden file byte for byte`() {
        // When version 2 arrives this test goes; the one above stays forever.
        assertEquals(1, ProgressExportFormat.CURRENT_VERSION)
        assertEquals(resource("/backup/export_v1.json").replace("\r\n", "\n").trimEnd(), GOLDEN_V1.encoded())
    }

    @Test
    fun `unknown fields are ignored and optional ones may be left out`() {
        val text = """
            {"format": "chess-puzzles-export", "formatVersion": 1, "comment": "made by hand",
             "exportedAt": "2026-12-08T10:00:00Z", "appVersion": "0.9.1",
             "playerRating": {"rating": 1600.5, "deviation": 80, "volatility": 0.06, "trend": "up"},
             "attempts": [{"puzzleId": "abcde", "completedAt": "2026-12-08T09:59:00.5Z", "result": "draw",
                           "tries": 1, "hintUsed": true, "solutionShown": false, "origin": "review",
                           "puzzleRating": 1500, "puzzleRatingDeviation": 75, "timeSpentMs": 12000,
                           "ratingAfter": {"rating": 1600.5, "deviation": 80, "volatility": 0.06}}]}
        """.trimIndent()
        val export = decodeOk(text)
        assertEquals(emptyMap(), export.settings)
        assertEquals(Instant.parse("2026-12-08T10:00:00Z").toEpochMilli(), export.exportedAtEpochMs)
        val attempt = export.attempts.single()
        assertEquals(Instant.parse("2026-12-08T09:59:00.500Z").toEpochMilli(), attempt.completedAtEpochMs)
        assertEquals(PuzzleResult.DRAW, attempt.result)
        assertEquals(PuzzleOrigin.REVIEW, attempt.origin)
        assertEquals(null, attempt.originTag)
        assertEquals(emptyList(), attempt.themes)
    }

    @Test
    fun `a byte-order mark and Windows line endings are fine`() {
        val export = madeUpHistory(5)
        assertEquals(export, decodeOk("\uFEFF" + export.encoded().replace("\n", "\r\n")))
    }

    @Test
    fun `an export with no attempts round-trips`() {
        val export = ProgressExport(0L, "0.7.0", PlayerRating.NEW_PLAYER, emptyList())
        assertEquals(export, decodeOk(export.encoded()))
    }

    // --- Failures ---------------------------------------------------------------------------

    @Test
    fun `files that are not exports are recognised as such`() {
        for (text in listOf(
            "", "   ", "hello", "42", "null", "[]", "[1, 2]", "{}", "\"chess-puzzles-export\"",
            """{"name": "something else"}""",
            """{"format": "chess-puzzles-packs", "formatVersion": 1, "packs": []}""",
            """{"format": 1, "formatVersion": 1}""",
            """{"formatVersion": 1, "attempts": []}""",
            "\u0089PNG\r\n\u001a\n\u0000\u0000\u0000\rIHDR",
        )) {
            val failure = assertFails<DecodeResult.WrongFormat>(text)
            assertEquals("This is not a Chess Puzzles export file.", failure.message)
        }
    }

    @Test
    fun `random bytes are not an export`() {
        val random = Random(3)
        repeat(50) {
            val bytes = random.nextBytes(random.nextInt(1, 2000))
            assertFails<DecodeResult.WrongFormat>(String(bytes, Charsets.ISO_8859_1))
        }
    }

    @Test
    fun `a file from a newer app says so`() {
        val text = madeUpHistory(2).encoded().replace("\"formatVersion\": 1,", "\"formatVersion\": 2,")
        val failure = assertFails<DecodeResult.NewerVersion>(text)
        assertEquals(2, failure.formatVersion)
        assertEquals(1, failure.newestSupported)
        assertTrue("newer version of the app" in failure.message)
        // Even if its contents look nothing like version 1.
        assertFails<DecodeResult.NewerVersion>("""{"format": "chess-puzzles-export", "formatVersion": 7, "progress": "?"}""")
    }

    @Test
    fun `damaged files say what is wrong`() {
        val good = madeUpHistory(3).encoded()
        val cases = mapOf(
            good.replace("\"formatVersion\": 1,", "") to "formatVersion",
            good.replace("\"formatVersion\": 1,", "\"formatVersion\": \"1\",") to "formatVersion",
            good.replace("\"formatVersion\": 1,", "\"formatVersion\": 1.5,") to "formatVersion",
            good.replace("\"formatVersion\": 1,", "\"formatVersion\": 0,") to "formatVersion",
            good.replaceFirst("\"result\": \"win\"", "\"result\": \"winn\"") to "winn",
            good.replaceFirst(Regex("\"tries\": \\d+"), "\"tries\": 0") to "attempts[0].tries",
            good.replaceFirst(Regex("\"tries\": \\d+"), "\"tries\": \"one\"") to "one",
            good.replaceFirst(Regex("\"completedAt\": \"[^\"]+\""), "\"completedAt\": \"yesterday\"") to "attempts[0].completedAt",
            good.replaceFirst(Regex("\"exportedAt\": \"[^\"]+\""), "\"exportedAt\": 1765000000000") to "exportedAt",
            good.replaceFirst(Regex("\"puzzleId\": \"[^\"]+\""), "\"puzzleId\": \"\"") to "attempts[0].puzzleId",
            good.replaceFirst(Regex("\"puzzleId\": \"[^\"]+\",\n"), "") to "puzzleId",
            good.replaceFirst(Regex("(\"playerRating\": \\{\\s*\"rating\": [^,]+,\\s*\"deviation\": )[^,]+"), "$1-5.0") to
                "playerRating",
            good.replace(Regex("\"attempts\": \\[[\\s\\S]*\\]\\s*\\}\\s*$"), "\"attempts\": {}\n}") to "attempts",
        )
        for ((text, mentioned) in cases) {
            assertTrue(text != good, "test case for $mentioned didn't change the file")
            val failure = assertFails<DecodeResult.Damaged>(text)
            assertTrue(mentioned in failure.problem, "\"$mentioned\" not in: ${failure.problem}")
            assertTrue(failure.problem.length <= 300 + mentioned.length + 50, failure.problem)
        }
    }

    @Test
    fun `a truncated export is damaged, not something else`() {
        val text = madeUpHistory(20).encoded()
        // Cut before the end of the format name, nothing says what the file was; from there on it's damaged.
        assertFails<DecodeResult.WrongFormat>(text.take(30))
        for (length in listOf(text.indexOf("export\"") + 7, 100,text.length / 3, text.length / 2, text.length - 2, text.length - 1)) {
            val failure = assertFails<DecodeResult.Damaged>(text.take(length))
            assertTrue("not valid JSON" in failure.problem, failure.problem)
        }
    }

    @Test
    fun `garbage inside an export is damaged`() {
        val text = madeUpHistory(20).encoded()
        val middle = text.length / 2
        assertFails<DecodeResult.Damaged>(text.substring(0, middle) + "\u0000\u0007#!garbage" + text.substring(middle))
        assertFails<DecodeResult.Damaged>(text.replaceFirst("{", "{{"))
    }

    @Test
    fun `deeply nested junk does not crash the reader`() {
        val nested = "{\"format\": \"chess-puzzles-export\", \"formatVersion\": 1, \"x\": " + "[".repeat(100_000)
        assertFails<DecodeResult.Damaged>(nested)
    }

    // --- Large files ------------------------------------------------------------------------

    @Test
    fun `fifty thousand attempts round-trip in reasonable time`() {
        val export = madeUpHistory(50_000)
        val start = System.nanoTime()
        val text = export.encoded()
        val back = decodeOk(text)
        val seconds = (System.nanoTime() - start) / 1e9
        println("50,000 attempts: ${text.length / 1_000_000.0} MB of JSON, encode + decode in %.2f s".format(seconds))
        assertTrue(sameProgress(export, back))
        assertEquals(export, back)
        assertTrue(seconds < 30, "took $seconds s")
    }

    // --- Comparing progress -----------------------------------------------------------------

    @Test
    fun `the same progress in another order and from another file counts as equal`() {
        val export = madeUpHistory(200)
        val other = export.copy(
            exportedAtEpochMs = export.exportedAtEpochMs + 86_400_000,
            appVersion = "0.7.1",
            settings = emptyMap(),
            attempts = export.attempts.shuffled(Random(1)),
        )
        assertEquals(emptyList(), progressDifferences(export, other))
    }

    @Test
    fun `any change to the progress is a difference`() {
        val export = madeUpHistory(50)
        val attempts = export.attempts
        val changes = listOf(
            export.copy(playerRating = export.playerRating.copy(rating = export.playerRating.rating + 1e-9)),
            export.copy(attempts = attempts.dropLast(1)),
            export.copy(attempts = attempts + attempts.last()),
            export.copy(attempts = attempts.mapIndexed { i, a -> if (i == 10) a.copy(hintUsed = !a.hintUsed) else a }),
            export.copy(attempts = attempts.mapIndexed { i, a -> if (i == 20) a.copy(completedAtEpochMs = a.completedAtEpochMs + 1) else a }),
            export.copy(attempts = attempts.mapIndexed { i, a -> if (i == 30) a.copy(themes = a.themes + "pin") else a }),
        )
        for (changed in changes) {
            val differences = progressDifferences(export, changed)
            assertTrue(differences.isNotEmpty(), "no difference found")
            assertTrue(!sameProgress(changed, export))
        }
    }
}

/** The contents of `export_v1.json`, written out by hand. */
internal val GOLDEN_V1 = ProgressExport(
    exportedAtEpochMs = Instant.parse("2026-12-08T09:15:30.250Z").toEpochMilli(),
    appVersion = "0.7.0",
    playerRating = PlayerRating(rating = 1534.8721603315632, deviation = 87.25, volatility = 0.059997),
    settings = mapOf("boardCoordinates" to "true", "pieceAnimations" to "true"),
    attempts = listOf(
        PuzzleAttempt(
            puzzleId = "00sHx", completedAtEpochMs = Instant.parse("2026-12-01T18:02:11.034Z").toEpochMilli(),
            tries = 1, result = PuzzleResult.WIN, hintUsed = false, solutionShown = false,
            origin = PuzzleOrigin.RATED, originTag = null, puzzleRating = 1480, puzzleRatingDeviation = 76,
            themes = listOf("advantage", "fork", "middlegame", "short"),
            openingTags = listOf("Sicilian_Defense", "Sicilian_Defense_Najdorf_Variation"),
            playerRatingAfter = 1612.4, playerDeviationAfter = 312.5, playerVolatilityAfter = 0.06,
        ),
        PuzzleAttempt(
            puzzleId = "01AbC", completedAtEpochMs = Instant.parse("2026-12-01T18:04:00.000Z").toEpochMilli(),
            tries = 1, result = PuzzleResult.DRAW, hintUsed = true, solutionShown = false,
            origin = PuzzleOrigin.THEME, originTag = "pin", puzzleRating = 1650, puzzleRatingDeviation = 80,
            themes = listOf("pin", "endgame"), openingTags = emptyList(),
            playerRatingAfter = 1608.0, playerDeviationAfter = 280.0, playerVolatilityAfter = 0.059999,
        ),
        PuzzleAttempt(
            puzzleId = "0zZ9q", completedAtEpochMs = Instant.parse("2026-12-02T07:30:59.999Z").toEpochMilli(),
            tries = 3, result = PuzzleResult.LOSS, hintUsed = true, solutionShown = true,
            origin = PuzzleOrigin.THEME, originTag = "Kings_Gambit", puzzleRating = 1720, puzzleRatingDeviation = 90,
            themes = listOf("crushing", "opening"), openingTags = listOf("Kings_Gambit", "Kings_Gambit_Accepted"),
            playerRatingAfter = 1534.8721603315632, playerDeviationAfter = 87.25, playerVolatilityAfter = 0.059997,
        ),
        PuzzleAttempt(
            puzzleId = "00sHx", completedAtEpochMs = Instant.parse("2026-12-03T21:00:00.001Z").toEpochMilli(),
            tries = 1, result = PuzzleResult.WIN, hintUsed = false, solutionShown = false,
            origin = PuzzleOrigin.REVIEW, originTag = null, puzzleRating = 1480, puzzleRatingDeviation = 76,
            themes = listOf("advantage", "fork", "middlegame", "short"),
            openingTags = listOf("Sicilian_Defense", "Sicilian_Defense_Najdorf_Variation"),
            playerRatingAfter = 1534.8721603315632, playerDeviationAfter = 87.25, playerVolatilityAfter = 0.059997,
        ),
    ),
)

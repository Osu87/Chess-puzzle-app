package io.github.osu87.chesspuzzles.core.backup

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.fail
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Proves that a version 2 can be added the way [VersionedJsonFormat] intends: a made-up version 2
 * (attempts grouped by day, with a time spent per puzzle) is added on top of the real version-1
 * reader, which is used exactly as the app ships it.
 */
class FormatMigrationTest {

    @Serializable
    data class ExportV2(
        val format: String,
        val formatVersion: Int,
        val appVersion: String,
        val rating: Double,
        val days: Map<String, List<AttemptV2>>,
    )

    @Serializable
    data class AttemptV2(val puzzleId: String, val result: String, val timeSpentMs: Long?)

    private val json = Json { ignoreUnknownKeys = true }

    private fun upgrade(v1: ExportV1) = ExportV2(
        format = v1.format,
        formatVersion = 2,
        appVersion = v1.appVersion,
        rating = v1.playerRating.rating,
        days = v1.attempts.groupBy({ it.completedAt.take(10) }) {
            AttemptV2(it.puzzleId, it.result.name.lowercase(), timeSpentMs = null)
        },
    )

    private val withV2 = ProgressExportFormat.format.then(
        read = { file -> json.decodeFromJsonElement(ExportV2.serializer(), file) },
        upgrade = ::upgrade,
    )

    private fun golden() = FormatMigrationTest::class.java.getResource("/backup/export_v1.json")?.readText()
        ?: fail("missing golden file")

    @Test
    fun `a version 1 file is read by the version 1 reader, then upgraded`() {
        assertEquals(2, withV2.latestVersion)
        val result = withV2.decode(golden()) { it }
        assertIs<DecodeResult.Success<ExportV2>>(result, "decode failed: $result")
        assertEquals(1, result.formatVersion)
        val v2 = result.value
        assertEquals(GOLDEN_V1.playerRating.rating, v2.rating)
        assertEquals(listOf("2026-12-01", "2026-12-02", "2026-12-03"), v2.days.keys.toList())
        assertEquals(
            listOf(AttemptV2("00sHx", "win", null), AttemptV2("01AbC", "draw", null)),
            v2.days.getValue("2026-12-01"),
        )
    }

    @Test
    fun `a version 2 file is read by the version 2 reader`() {
        val text = """{"format": "chess-puzzles-export", "formatVersion": 2, "appVersion": "0.9.0", "rating": 1700.5,
            "days": {"2027-03-01": [{"puzzleId": "abc", "result": "loss", "timeSpentMs": 41000}]}}"""
        val result = withV2.decode(text) { it }
        assertIs<DecodeResult.Success<ExportV2>>(result, "decode failed: $result")
        assertEquals(2, result.formatVersion)
        assertEquals(41_000L, result.value.days.getValue("2027-03-01").single().timeSpentMs)

        // The app as shipped, which only knows version 1, says this file is from a newer app.
        assertEquals(DecodeResult.NewerVersion(2, 1), ProgressExportFormat.decode(text))
    }

    @Test
    fun `the chain still refuses versions newer than its newest`() {
        val result = withV2.decode("""{"format": "chess-puzzles-export", "formatVersion": 3}""") { it }
        assertEquals(DecodeResult.NewerVersion(3, 2), result)
    }

    @Test
    fun `an upgrade step that rejects the data makes the file damaged`() {
        val strict = ProgressExportFormat.format.then(
            read = { error("not used") },
            upgrade = { v1 -> require(v1.attempts.size > 100) { "too few attempts to upgrade" }; v1 },
        )
        val result = strict.decode(golden()) { it }
        assertIs<DecodeResult.Damaged>(result)
        assertEquals("too few attempts to upgrade", result.problem)
    }
}

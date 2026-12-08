package io.github.osu87.chesspuzzles.core.packs

import io.github.osu87.chesspuzzles.core.backup.DecodeResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

private fun sample(): String =
    PackIndexTest::class.java.getResource("/packs/packs.json")?.readText(Charsets.UTF_8)
        ?: fail("missing test resource /packs/packs.json")

private fun parseOk(text: String): PackIndex {
    val result = PackIndexFormat.parse(text)
    assertIs<DecodeResult.Success<PackIndex>>(result, "parse failed: $result")
    return result.value
}

private const val HASH = "2539441cf8555f0c68c79378cce9c6f5e14553cc2f986c5321dc9c973945d336"

private fun indexWith(vararg packs: String) =
    """{"format": "chess-puzzles-packs", "formatVersion": 1, "packs": [${packs.joinToString(",")}]}"""

private fun pack(
    id: String = "more-1",
    file: String = "\"more-1.sqlite.gz\"",
    sha256: String = "\"$HASH\"",
    puzzleCount: String = "10",
    minRating: Int = 400,
    compressedSize: String = "100",
    extra: String = "",
) = """{"id": "$id", "name": "More", "description": "d", "puzzleCount": $puzzleCount, "minRating": $minRating,
       "maxRating": 2000, "schemaVersion": 1, "file": $file, "compressedSize": $compressedSize,
       "uncompressedSize": 300, "sha256": $sha256 $extra}"""

class PackIndexTest {

    @Test
    fun `the index built by build_pack_py parses`() {
        val result = PackIndexFormat.parse(sample())
        assertIs<DecodeResult.Success<PackIndex>>(result, "parse failed: $result")
        assertEquals(1, result.formatVersion)
        val packs = result.value.packs
        assertEquals(listOf("more-1", "more-2"), packs.map { it.id })
        val first = packs[0]
        assertEquals("More puzzles 1", first.name)
        assertTrue("8,001-16,000" in first.description)
        assertEquals(200_000, first.puzzleCount)
        assertEquals(399, first.minRating)
        assertEquals(3313, first.maxRating)
        assertEquals(1, first.schemaVersion)
        assertEquals("more-1.sqlite.gz", first.file)
        assertEquals(19_630_972L, first.compressedSize)
        assertEquals(53_858_304L, first.uncompressedSize)
        assertEquals(HASH, first.sha256)
        assertEquals(196_576, packs[1].puzzleCount)
        assertTrue(packs.all { it.compressedSize < it.uncompressedSize })
    }

    @Test
    fun `an empty index is fine`() {
        assertEquals(emptyList(), parseOk(indexWith()).packs)
    }

    @Test
    fun `unknown fields are ignored, the description is optional and hashes are lower-cased`() {
        val text = """{"format": "chess-puzzles-packs", "formatVersion": 1, "updated": "2027-01-01",
            "packs": [{"id": "x", "name": "X", "puzzleCount": 1, "minRating": 5, "maxRating": 5, "schemaVersion": 1,
            "file": "x.sqlite.gz", "compressedSize": 1, "uncompressedSize": 2, "sha256": "${HASH.uppercase()}",
            "license": "CC0"}]}"""
        val entry = parseOk(text).packs.single()
        assertEquals("", entry.description)
        assertEquals(HASH, entry.sha256)
    }

    @Test
    fun `other files are not a pack index`() {
        for (text in listOf("", "<html>Not found</html>", "[]", "{}", """{"format": "chess-puzzles-export", "formatVersion": 1}""")) {
            assertIs<DecodeResult.WrongFormat>(PackIndexFormat.parse(text), text)
        }
    }

    @Test
    fun `an index from a newer app says so`() {
        val result = PackIndexFormat.parse("""{"format": "chess-puzzles-packs", "formatVersion": 2, "packs": "?"}""")
        assertIs<DecodeResult.NewerVersion>(result)
        assertEquals(2, result.formatVersion)
    }

    @Test
    fun `broken entries make the index damaged, saying which`() {
        val cases = mapOf(
            indexWith(pack(id = "More_1")) to "packs[0].id",
            indexWith(pack(id = "")) to "packs[0].id",
            indexWith(pack(id = "../etc")) to "packs[0].id",
            indexWith(pack(), pack()) to "listed twice",
            indexWith(pack(sha256 = "\"abc\"")) to "packs[0].sha256",
            indexWith(pack(puzzleCount = "0")) to "packs[0].puzzleCount",
            indexWith(pack(puzzleCount = "\"many\"")) to "many",
            indexWith(pack(minRating = 2500)) to "minRating",
            indexWith(pack(compressedSize = "-1")) to "size",
            indexWith(pack(file = "\"\"")) to "packs[0].file",
            indexWith(pack(file = "\"ftp://example.org/a.gz\"")) to "packs[0].file",
            indexWith(pack(file = "\"//evil.example/a.gz\"")) to "packs[0].file",
            indexWith(pack(file = "\"a file.gz\"")) to "packs[0].file",
            indexWith(pack(file = "null")) to "file",
            """{"format": "chess-puzzles-packs", "formatVersion": 1}""" to "packs",
            """{"format": "chess-puzzles-packs", "packs": []}""" to "formatVersion",
            sample().take(400) to "not valid JSON",
        )
        for ((text, mentioned) in cases) {
            val result = PackIndexFormat.parse(text)
            assertIs<DecodeResult.Damaged>(result, "expected damaged for $mentioned, got $result")
            assertTrue(mentioned in result.problem, "\"$mentioned\" not in: ${result.problem}")
        }
    }

    // --- URLs -------------------------------------------------------------------------------

    @Test
    fun `file locations resolve against the index URL`() {
        val cases = listOf(
            Triple("https://example.org/packs/packs.json", "more-1.sqlite.gz", "https://example.org/packs/more-1.sqlite.gz"),
            Triple("https://example.org/packs/", "more-1.sqlite.gz", "https://example.org/packs/more-1.sqlite.gz"),
            // Without a trailing slash, "packs" is a file name, as in a browser.
            Triple("https://example.org/packs", "more-1.sqlite.gz", "https://example.org/more-1.sqlite.gz"),
            Triple("https://example.org", "more-1.sqlite.gz", "https://example.org/more-1.sqlite.gz"),
            Triple("https://example.org/a/b/packs.json?token=1", "../files/x.gz", "https://example.org/a/files/x.gz"),
            Triple("https://example.org/a/packs.json", "/root.gz", "https://example.org/root.gz"),
            Triple("https://example.org/a/packs.json", "sub/x%20y.gz", "https://example.org/a/sub/x%20y.gz"),
            Triple("https://example.org/a/packs.json", "https://cdn.example.net/x.gz", "https://cdn.example.net/x.gz"),
            Triple("http://10.0.2.2:8000/packs.json", "more-2.sqlite.gz", "http://10.0.2.2:8000/more-2.sqlite.gz"),
            Triple(
                "https://github.com/o/r/releases/download/packs-1/packs.json", "more-1.sqlite.gz",
                "https://github.com/o/r/releases/download/packs-1/more-1.sqlite.gz",
            ),
        )
        for ((index, file, expected) in cases) {
            assertEquals(expected, resolvePackUrl(index, file), "$index + $file")
        }
    }

    @Test
    fun `a relative or broken index URL resolves to nothing`() {
        assertNull(resolvePackUrl("packs/packs.json", "a.gz"))
        assertNull(resolvePackUrl("mailto:someone@example.org", "a.gz"))
        assertNull(resolvePackUrl("https://exa mple.org/packs.json", "a.gz"))
        assertNull(resolvePackUrl("", "a.gz"))
    }

    @Test
    fun `entries give their own file URL`() {
        val entry = parseOk(sample()).packs[1]
        assertEquals("http://localhost:8000/more-2.sqlite.gz", entry.fileUrl("http://localhost:8000/packs.json"))
    }
}

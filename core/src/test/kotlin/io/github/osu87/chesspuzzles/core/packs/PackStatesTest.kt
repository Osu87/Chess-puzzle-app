package io.github.osu87.chesspuzzles.core.packs

import kotlin.test.Test
import kotlin.test.assertEquals

class PackStatesTest {

    private fun entry(id: String, sha: Char = 'a', size: Long = 1000, schema: Int = 1) = PackEntry(
        id = id, name = id, description = "", puzzleCount = 10, minRating = 400, maxRating = 3000,
        schemaVersion = schema, file = "$id.sqlite.gz", compressedSize = 400, uncompressedSize = size,
        sha256 = sha.toString().repeat(64),
    )

    private fun installed(id: String, sha: Char = 'a', size: Long = 1000) =
        InstalledPack(id, size, sha.toString().repeat(64))

    private fun states(index: List<PackEntry>, mine: List<InstalledPack>) =
        packStatuses(index, mine).map { it.id to it.state }

    @Test
    fun `nothing installed means everything usable is available`() {
        assertEquals(
            listOf("more-1" to PackState.AVAILABLE, "more-2" to PackState.AVAILABLE),
            states(listOf(entry("more-1"), entry("more-2")), emptyList()),
        )
    }

    @Test
    fun `an installed pack that matches the listing is installed`() {
        val statuses = packStatuses(listOf(entry("more-1")), listOf(installed("more-1")))
        assertEquals(PackState.INSTALLED, statuses.single().state)
        assertEquals(entry("more-1"), statuses.single().listed)
        assertEquals(installed("more-1"), statuses.single().installed)
    }

    @Test
    fun `hashes compare without regard to case`() {
        val mine = InstalledPack("more-1", 1000, "A".repeat(64))
        assertEquals(PackState.INSTALLED, packStatuses(listOf(entry("more-1")), listOf(mine)).single().state)
    }

    @Test
    fun `a different file under the same id is an update`() {
        assertEquals(
            listOf("more-1" to PackState.UPDATE_AVAILABLE, "more-2" to PackState.UPDATE_AVAILABLE),
            states(
                listOf(entry("more-1", sha = 'b'), entry("more-2", size = 2000)),
                listOf(installed("more-1"), installed("more-2")),
            ),
        )
    }

    @Test
    fun `packs for a newer app can't be downloaded, and don't replace an installed one`() {
        assertEquals(
            listOf("more-3" to PackState.NEEDS_NEWER_APP, "more-1" to PackState.INSTALLED),
            states(listOf(entry("more-3", schema = 2), entry("more-1", sha = 'b', schema = 2)), listOf(installed("more-1"))),
        )
        assertEquals(
            PackState.AVAILABLE,
            packStatuses(listOf(entry("more-3", schema = 2)), emptyList(), supportedSchemaVersion = 2).single().state,
        )
    }

    @Test
    fun `installed packs the index dropped come last, by id`() {
        val statuses = packStatuses(listOf(entry("more-2")), listOf(installed("zeta"), installed("more-2"), installed("alpha")))
        assertEquals(
            listOf("more-2" to PackState.INSTALLED, "alpha" to PackState.NO_LONGER_LISTED, "zeta" to PackState.NO_LONGER_LISTED),
            statuses.map { it.id to it.state },
        )
        assertEquals(null, statuses[1].listed)
        assertEquals(installed("alpha"), statuses[1].installed)
    }

    @Test
    fun `a mix keeps the index order`() {
        assertEquals(
            listOf(
                "more-3" to PackState.AVAILABLE,
                "more-1" to PackState.INSTALLED,
                "more-2" to PackState.UPDATE_AVAILABLE,
                "old" to PackState.NO_LONGER_LISTED,
            ),
            states(
                listOf(entry("more-3"), entry("more-1"), entry("more-2", sha = 'c')),
                listOf(installed("old"), installed("more-2"), installed("more-1")),
            ),
        )
    }

    @Test
    fun `an empty index with nothing installed is an empty screen`() {
        assertEquals(emptyList(), packStatuses(emptyList(), emptyList()))
    }
}

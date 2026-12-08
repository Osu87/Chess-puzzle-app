package io.github.osu87.chesspuzzles.ui.practice

import io.github.osu87.chesspuzzles.data.puzzles.PracticeTag
import io.github.osu87.chesspuzzles.data.puzzles.TagKind
import io.github.osu87.chesspuzzles.data.puzzles.TagRow
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

private fun theme(name: String, count: Int) = TagRow(PracticeTag(TagKind.THEME, name), null, count)
private fun opening(name: String, family: String, count: Int) = TagRow(PracticeTag(TagKind.OPENING, name), family, count)

/** A few themes and openings, with an opening that has the same name as a theme. */
private val ROWS = listOf(
    theme("fork", 900),
    theme("mateIn2", 500),
    theme("someNewTheme", 3),
    opening("Sicilian_Defense", "Sicilian_Defense", 1000),
    opening("Sicilian_Defense_Najdorf_Variation", "Sicilian_Defense", 211),
    opening("Sicilian_Defense_Other_variations", "Sicilian_Defense", 50),
    opening("Kings_Gambit", "Kings_Gambit", 40),
    opening("Kings_Gambit_Accepted", "Kings_Gambit_Accepted", 30),
    opening("fork", "fork", 1),
)

class PracticeCatalogueTest {

    private val catalogue = PracticeCatalogue(ROWS)

    private fun tags(rows: List<PracticeRow>) = rows.mapNotNull {
        when (it) {
            is PracticeRow.ThemeRow -> it.choice.tag
            is PracticeRow.FamilyRow -> it.choice.tag
            is PracticeRow.VariationRow -> it.choice.tag
            is PracticeRow.HitRow -> it.choice.tag
            is PracticeRow.GroupHeader -> null
        }
    }

    @Test
    fun everyTagAppearsOnceInItsListWithItsCount() {
        val themeRows = catalogue.themeRows()
        val openingRows = catalogue.openingRows(expanded = catalogue.families.map { it.family.tag }.toSet())
        val listed = tags(themeRows) + tags(openingRows)
        assertEquals(ROWS.map { it.tag }.toSet(), listed.toSet())
        assertEquals(listed.size, listed.toSet().size)
        // Headers come before their themes; an unknown theme still has a group.
        assertEquals(listOf("Tactical motifs", "Fork", "Checkmates", "Mate in 2", "Other", "Some new theme"),
            themeRows.map { if (it is PracticeRow.GroupHeader) it.title else (it as PracticeRow.ThemeRow).choice.name })
        for (row in ROWS) {
            val count = (themeRows + openingRows).firstNotNullOf { r ->
                when (r) {
                    is PracticeRow.ThemeRow -> r.choice.takeIf { it.tag == row.tag }
                    is PracticeRow.FamilyRow -> r.choice.takeIf { it.tag == row.tag }
                    is PracticeRow.VariationRow -> r.choice.takeIf { it.tag == row.tag }
                    else -> null
                }
            }.puzzleCount
            assertEquals(row.puzzleCount, count, row.tag.toString())
        }
    }

    @Test
    fun familiesComeFromTheDataAndOpenToShowTheirVariations() {
        val closed = catalogue.openingRows(emptySet())
        assertTrue(closed.all { it is PracticeRow.FamilyRow })
        // King's Gambit Accepted is its own family in the data, though its tag starts with another's.
        assertEquals(listOf("fork", "King's Gambit", "King's Gambit Accepted", "Sicilian Defense"),
            closed.map { (it as PracticeRow.FamilyRow).choice.name })
        val open = catalogue.openingRows(setOf("Sicilian_Defense"))
        val sicilian = open.indexOfFirst { it.key == "family:Sicilian_Defense" }
        assertEquals(2, (open[sicilian] as PracticeRow.FamilyRow).variationCount)
        assertEquals(listOf("Najdorf Variation", "Other variations"),
            open.drop(sicilian + 1).map { (it as PracticeRow.VariationRow).choice.shortName })
        assertEquals("Sicilian Defense: Najdorf Variation", (open[sicilian + 1] as PracticeRow.VariationRow).choice.name)
        // Keys are unique, as the lazy list needs.
        assertEquals(open.size, open.map { it.key }.toSet().size)
    }

    @Test
    fun aThemeAndAnOpeningWithTheSameNameStayApart() {
        val hits = catalogue.search("fork").map { (it as PracticeRow.HitRow).choice }
        assertEquals(
            setOf(PracticeTag(TagKind.THEME, "fork") to 900, PracticeTag(TagKind.OPENING, "fork") to 1),
            hits.map { it.tag to it.puzzleCount }.toSet(),
        )
        val keys = catalogue.search("fork").map { it.key }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun searchFindsVariationsByFamilyAndName() {
        val hits = catalogue.search("sic naj").map { (it as PracticeRow.HitRow).choice.tag.name }
        assertEquals(listOf("Sicilian_Defense_Najdorf_Variation"), hits)
        assertEquals(emptyList(), catalogue.search("  "))
    }

    @Test
    fun theLoaderBuildsOnceAndRetriesAfterAFailure() = runTest {
        var builds = 0
        val loader = PracticeCatalogueLoader {
            builds++
            if (builds == 1) error("disk") else PracticeCatalogue(ROWS)
        }
        assertTrue(runCatching { loader.catalogue() }.isFailure)
        val first = loader.catalogue()
        assertTrue(first === loader.catalogue())
        assertEquals(2, builds)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class PracticeViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun loadsThenShowsThemesOpeningsAndSearchResults() = runTest(dispatcher) {
        val gate = CompletableDeferred<PracticeCatalogue>()
        val vm = PracticeViewModel { gate.await() }
        runCurrent()
        assertTrue(vm.state.value.loading)
        gate.complete(PracticeCatalogue(ROWS))
        runCurrent()

        val state = vm.state.value
        assertFalse(state.loading)
        assertEquals(PracticeTab.THEMES, state.tab)
        assertTrue(state.rows.first() is PracticeRow.GroupHeader)

        vm.selectTab(PracticeTab.OPENINGS)
        assertTrue(vm.state.value.rows.all { it is PracticeRow.FamilyRow })
        vm.toggleFamily("Sicilian_Defense")
        assertEquals(2, vm.state.value.rows.count { it is PracticeRow.VariationRow })

        vm.setQuery("najdorf")
        assertTrue(vm.state.value.searching)
        assertEquals("Sicilian_Defense_Najdorf_Variation", (vm.state.value.rows.single() as PracticeRow.HitRow).choice.tag.name)

        // Clearing the search goes back to the tab as it was left, family still open.
        vm.setQuery("")
        assertEquals(PracticeTab.OPENINGS, vm.state.value.tab)
        vm.toggleFamily("Sicilian_Defense")
        assertEquals(0, vm.state.value.rows.count { it is PracticeRow.VariationRow })
    }

    @Test
    fun aFailedLoadSaysSoAndCanBeRetried() = runTest(dispatcher) {
        var fail = true
        val vm = PracticeViewModel { if (fail) error("disk") else PracticeCatalogue(ROWS) }
        runCurrent()
        assertTrue(vm.state.value.failed)
        fail = false
        vm.retry()
        runCurrent()
        assertFalse(vm.state.value.failed)
        assertTrue(vm.state.value.rows.isNotEmpty())
    }
}

package io.github.osu87.chesspuzzles.core.themes

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OpeningCatalogueTest {

    private val families = OpeningCatalogue.families(StarterSetTags.openings)

    // ---- The starter set ----

    @Test
    fun `the starter set has the 135 families and 1029 variations this test expects`() {
        assertEquals(135, StarterSetTags.families.size)
        assertEquals(1029, StarterSetTags.variations.size)
    }

    @Test
    fun `every opening of the starter set appears once, under the family the data gives it`() {
        assertEquals(135, families.size)
        assertEquals(1029, families.sumOf { it.variations.size })

        val familyOfTag = HashMap<String, String>()
        for (family in families) {
            assertTrue(family.family.isFamily)
            for (opening in family.variations + family.family) {
                assertEquals(null, familyOfTag.put(opening.tag, family.family.tag), "${opening.tag} is listed twice")
                assertEquals(family.family.tag, opening.familyTag)
            }
        }
        assertEquals(StarterSetTags.openings.associate { it.tag to it.family }, familyOfTag)
    }

    @Test
    fun `every opening of the starter set has a display name`() {
        for (row in StarterSetTags.openings) {
            val opening = OpeningCatalogue.opening(row.tag, row.family)
            for (name in listOf(opening.name, opening.familyName, opening.fullName)) {
                assertTrue(name.isNotBlank(), "${row.tag} has an empty name")
                assertEquals(name.trim(), name, "${row.tag}: '$name'")
                assertFalse('_' in name, "${row.tag}: '$name' still has an underscore")
                assertFalse("  " in name, "${row.tag}: '$name' has a double space")
            }
        }
    }

    @Test
    fun `a variation of the starter set is shown without its family in front`() {
        for (row in StarterSetTags.variations) {
            val opening = OpeningCatalogue.opening(row.tag, row.family)

            assertFalse(opening.isFamily)
            assertEquals(OpeningCatalogue.displayName(row.family), opening.familyName)
            assertEquals(OpeningCatalogue.displayName(row.tag), "${opening.familyName} ${opening.name}", row.tag)
            assertEquals("${opening.familyName}: ${opening.name}", opening.fullName)
        }
    }

    @Test
    fun `names are unique where the list shows them together`() {
        val familyNames = families.map { it.family.name }
        assertEquals(familyNames.size, familyNames.toSet().size, "two families share a name")
        for (family in families) {
            val names = family.variations.map { it.name }
            assertEquals(names.size, names.toSet().size, "two variations of ${family.family.name} share a name")
        }
    }

    @Test
    fun `families are in alphabetical order and Other variations comes last`() {
        val familyNames = families.map { it.family.name }
        assertEquals(familyNames.sortedBy { it.lowercase() }, familyNames)
        assertEquals("Alekhine Defense", familyNames.first())
        assertEquals("Zukertort Opening", familyNames.last())

        for (family in families) {
            val names = family.variations.map { it.name }
            val named = names.filter { it != "Other variations" }
            assertEquals(named.sortedBy { it.lowercase() }, named, family.family.name)
            if ("Other variations" in names) assertEquals("Other variations", names.last(), family.family.name)
        }
    }

    @Test
    fun `a family whose tag starts with another family's tag keeps its own variations`() {
        val byName = families.associateBy { it.family.name }
        val gambit = byName.getValue("King's Gambit")
        val accepted = byName.getValue("King's Gambit Accepted")
        val declined = byName.getValue("King's Gambit Declined")

        assertEquals("Kings_Gambit", gambit.family.tag)
        assertEquals("Kings_Gambit_Accepted", accepted.family.tag)
        assertTrue(accepted.variations.any { it.name == "Bishop's Gambit" })
        assertTrue(accepted.variations.any { it.name == "King's Knight's Gambit" })
        assertTrue(declined.variations.any { it.name == "Falkbeer Countergambit" })
        // Cutting the names would have put these under "King's Gambit" as "Accepted ..." and "Declined ...".
        assertTrue(gambit.variations.none { it.name.startsWith("Accepted") || it.name.startsWith("Declined") })
        assertTrue(gambit.variations.all { it.tag.startsWith("Kings_Gambit_") })

        val englund = byName.getValue("Englund Gambit Complex Declined")
        assertTrue(englund.variations.all { it.familyTag == "Englund_Gambit_Complex_Declined" })
    }

    // ---- Display names ----

    @Test
    fun `underscores become spaces`() {
        assertEquals("Sicilian Defense", OpeningCatalogue.displayName("Sicilian_Defense"))
        assertEquals("Caro-Kann Defense", OpeningCatalogue.displayName("Caro-Kann_Defense"))
        assertEquals("King's Indian Attack with Bf5", OpeningCatalogue.displayName("Kings_Indian_Attack_with_Bf5"))
        assertEquals("Other variations", OpeningCatalogue.displayName("Other_variations"))
        assertEquals("150 Attack", OpeningCatalogue.displayName("150_Attack"))
    }

    @Test
    fun `possessives get their apostrophe back`() {
        assertEquals("King's Gambit", OpeningCatalogue.displayName("Kings_Gambit"))
        assertEquals("Queen's Pawn Game", OpeningCatalogue.displayName("Queens_Pawn_Game"))
        assertEquals("Pseudo Queen's Indian Defense", OpeningCatalogue.displayName("Pseudo_Queens_Indian_Defense"))
        assertEquals("Bishop's Opening", OpeningCatalogue.displayName("Bishops_Opening"))
        assertEquals("Petrov's Defense", OpeningCatalogue.displayName("Petrovs_Defense"))
        assertEquals("Anderssen's Opening", OpeningCatalogue.displayName("Anderssens_Opening"))
        assertEquals("King's Knight's Gambit", OpeningCatalogue.displayName("Kings_Knights_Gambit"))
        assertEquals("From's Gambit", OpeningCatalogue.displayName("Froms_Gambit"))
        assertEquals("Lion's Jaw", OpeningCatalogue.displayName("Lions_Jaw"))
        assertEquals("Beginner's Trap", OpeningCatalogue.displayName("Beginners_Trap"))
        assertEquals("St. Patrick's Attack", OpeningCatalogue.displayName("St_Patricks_Attack"))
    }

    @Test
    fun `plurals and names that end in s are left alone`() {
        assertEquals("Four Knights Game", OpeningCatalogue.displayName("Four_Knights_Game"))
        assertEquals("Two Knights Defense", OpeningCatalogue.displayName("Two_Knights_Defense"))
        assertEquals("Knights Variation", OpeningCatalogue.displayName("Knights_Variation"))
        assertEquals("Four Pawns Attack", OpeningCatalogue.displayName("Four_Pawns_Attack"))
        assertEquals("Two Bishops Variation", OpeningCatalogue.displayName("Two_Bishops_Variation"))
        assertEquals("Rooks Swap Line", OpeningCatalogue.displayName("Rooks_Swap_Line"))
        assertEquals("Mieses Opening", OpeningCatalogue.displayName("Mieses_Opening"))
        assertEquals("Barnes Defense", OpeningCatalogue.displayName("Barnes_Defense"))
        assertEquals("Keres Variation", OpeningCatalogue.displayName("Keres_Variation"))
        assertEquals("Evans Gambit", OpeningCatalogue.displayName("Evans_Gambit"))
        assertEquals("Cambridge Springs Defense", OpeningCatalogue.displayName("Cambridge_Springs_Defense"))
        assertEquals("Leonardis Variation", OpeningCatalogue.displayName("Leonardis_Variation"))
    }

    @Test
    fun `other marks that the tags have lost come back`() {
        assertEquals("St. George Defense", OpeningCatalogue.displayName("St_George_Defense"))
        assertEquals("Van't Kruijs Opening", OpeningCatalogue.displayName("Vant_Kruijs_Opening"))
        assertEquals("O'Kelly Variation", OpeningCatalogue.displayName("OKelly_Variation"))
        assertEquals("O'Sullivan Gambit", OpeningCatalogue.displayName("OSullivan_Gambit"))
        assertEquals("Owen Defense", OpeningCatalogue.displayName("Owen_Defense"))
    }

    @Test
    fun `no word of the starter set that ends in s is changed by accident`() {
        // Every word the display names change, with what it becomes.
        val changed = HashMap<String, String>()
        for (row in StarterSetTags.openings) {
            val words = row.tag.split('_')
            val shown = OpeningCatalogue.displayName(row.tag).split(' ')
            assertEquals(words.size, shown.size, row.tag)
            for ((word, shownWord) in words.zip(shown)) if (word != shownWord) changed[word] = shownWord
        }

        assertEquals(
            mapOf(
                "Kings" to "King's",
                "Queens" to "Queen's",
                "Bishops" to "Bishop's",
                "Knights" to "Knight's", // only in "King's Knight's Gambit"
                "Anderssens" to "Anderssen's",
                "Beginners" to "Beginner's",
                "Birds" to "Bird's",
                "Blackmars" to "Blackmar's",
                "Froms" to "From's",
                "Gellers" to "Geller's",
                "Keenes" to "Keene's",
                "Lions" to "Lion's",
                "Mengarinis" to "Mengarini's",
                "Patricks" to "Patrick's",
                "Petrovs" to "Petrov's",
                "OKelly" to "O'Kelly",
                "OSullivan" to "O'Sullivan",
                "St" to "St.",
                "Vant" to "Van't",
            ),
            changed,
        )
    }

    @Test
    fun `a display name is never empty`() {
        assertEquals("Unnamed opening", OpeningCatalogue.displayName(""))
        assertEquals("_", OpeningCatalogue.displayName("_"))
        assertEquals("Benoni", OpeningCatalogue.displayName("_Benoni__"))
    }

    // ---- One opening ----

    @Test
    fun `a variation`() {
        val najdorf = OpeningCatalogue.opening("Sicilian_Defense_Najdorf_Variation", "Sicilian_Defense")

        assertEquals(
            Opening(
                tag = "Sicilian_Defense_Najdorf_Variation",
                familyTag = "Sicilian_Defense",
                name = "Najdorf Variation",
                familyName = "Sicilian Defense",
            ),
            najdorf,
        )
        assertFalse(najdorf.isFamily)
        assertEquals("Sicilian Defense: Najdorf Variation", najdorf.fullName)
    }

    @Test
    fun `a family`() {
        val sicilian = OpeningCatalogue.opening("Sicilian_Defense", "Sicilian_Defense")

        assertEquals(Opening("Sicilian_Defense", "Sicilian_Defense", "Sicilian Defense", "Sicilian Defense"), sicilian)
        assertTrue(sicilian.isFamily)
        assertEquals("Sicilian Defense", sicilian.fullName)
    }

    @Test
    fun `the family comes from the data, not from the start of the tag`() {
        val tag = "Kings_Gambit_Accepted_Bishops_Gambit"

        assertEquals("Bishop's Gambit", OpeningCatalogue.opening(tag, "Kings_Gambit_Accepted").name)
        assertEquals("King's Gambit Accepted", OpeningCatalogue.opening(tag, "Kings_Gambit_Accepted").familyName)
        // The same tag filed under the shorter family would read differently.
        assertEquals("Accepted Bishop's Gambit", OpeningCatalogue.opening(tag, "Kings_Gambit").name)
    }

    @Test
    fun `odd data still gives a family and a name`() {
        // A tag that does not start with its family's tag keeps its whole name.
        val stray = OpeningCatalogue.opening("Zukertort_Opening_Dutch_Variation", "Dutch_Defense")
        assertEquals("Dutch_Defense", stray.familyTag)
        assertEquals("Zukertort Opening Dutch Variation", stray.name)
        assertEquals("Dutch Defense: Zukertort Opening Dutch Variation", stray.fullName)

        // No family at all: the opening is its own family.
        val alone = OpeningCatalogue.opening("Ware_Opening", "")
        assertTrue(alone.isFamily)
        assertEquals("Ware Opening", alone.name)
    }

    // ---- Grouping ----

    @Test
    fun `openings are grouped by family`() {
        val grouped = OpeningCatalogue.families(
            listOf(
                OpeningTag("Sicilian_Defense_Other_variations", "Sicilian_Defense"),
                OpeningTag("Sicilian_Defense_Najdorf_Variation", "Sicilian_Defense"),
                OpeningTag("French_Defense", "French_Defense"),
                OpeningTag("Sicilian_Defense", "Sicilian_Defense"),
                OpeningTag("Sicilian_Defense_Alapin_Variation", "Sicilian_Defense"),
                OpeningTag("Sicilian_Defense_Najdorf_Variation", "Sicilian_Defense"), // given twice
            ),
        )

        assertEquals(listOf("French Defense", "Sicilian Defense"), grouped.map { it.family.name })
        assertEquals(emptyList(), grouped[0].variations)
        assertEquals(listOf("Alapin Variation", "Najdorf Variation", "Other variations"), grouped[1].variations.map { it.name })
    }

    @Test
    fun `a family appears even when only its variations are given`() {
        val grouped = OpeningCatalogue.families(listOf(OpeningTag("Ruy_Lopez_Berlin_Defense", "Ruy_Lopez")))

        assertEquals(1, grouped.size)
        assertEquals(Opening("Ruy_Lopez", "Ruy_Lopez", "Ruy Lopez", "Ruy Lopez"), grouped.single().family)
        assertEquals(listOf("Berlin Defense"), grouped.single().variations.map { it.name })
    }

    @Test
    fun `no openings give no families`() {
        assertEquals(emptyList(), OpeningCatalogue.families(emptyList()))
    }
}

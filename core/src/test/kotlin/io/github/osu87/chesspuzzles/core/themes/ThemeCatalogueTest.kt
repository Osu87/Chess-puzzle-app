package io.github.osu87.chesspuzzles.core.themes

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ThemeCatalogueTest {

    @Test
    fun `the starter set has the 73 themes this test expects`() {
        assertEquals(73, StarterSetTags.themes.size)
    }

    @Test
    fun `no theme of the starter set falls into Other`() {
        val inOther = StarterSetTags.themes.keys.filter { ThemeCatalogue.theme(it).group == ThemeGroup.OTHER }

        assertEquals(emptyList(), inOther)
    }

    @Test
    fun `every theme of the starter set appears in exactly one group of the theme list`() {
        val sections = ThemeCatalogue.sections(StarterSetTags.themes.keys)
        val listed = sections.flatMap { section -> section.themes.map { it.tag } }

        assertEquals(StarterSetTags.themes.keys, listed.toSet())
        assertEquals(listed.size, listed.toSet().size, "a theme is listed twice")
        assertTrue(sections.none { it.group == ThemeGroup.OTHER })
        for (section in sections) {
            assertTrue(section.themes.all { it.group == section.group }, "wrong group in ${section.group}")
        }
    }

    @Test
    fun `the catalogue knows exactly the themes of the starter set`() {
        assertEquals(StarterSetTags.themes.keys, ThemeCatalogue.all.map { it.tag }.toSet())
        assertEquals(73, ThemeCatalogue.all.size)
    }

    @Test
    fun `every theme has its own name and a one-line description`() {
        for (theme in ThemeCatalogue.all) {
            assertTrue(theme.name.isNotBlank(), "${theme.tag} has no name")
            assertEquals(theme.name.trim(), theme.name)
            assertTrue(theme.name.first().isUpperCase(), "${theme.tag}: name '${theme.name}' should start with a capital")
            assertTrue(theme.description.length in 20..130, "${theme.tag}: description is ${theme.description.length} long")
            assertTrue(theme.description.endsWith("."), "${theme.tag}: description should end with a full stop")
            assertTrue('\n' !in theme.description, "${theme.tag}: description has more than one line")
            assertNotEquals(ThemeGroup.OTHER, theme.group)
        }
        val names = ThemeCatalogue.all.map { it.name }
        assertEquals(names.size, names.toSet().size, "two themes share a name")
        val descriptions = ThemeCatalogue.all.map { it.description }
        assertEquals(descriptions.size, descriptions.toSet().size, "two themes share a description")
    }

    @Test
    fun `the groups come in display order and none is empty`() {
        val sections = ThemeCatalogue.sections()

        assertEquals(
            listOf(
                "Tactical motifs" to 15,
                "Advanced tactics" to 10,
                "Checkmates" to 6,
                "Mate patterns" to 19,
                "Endgames" to 6,
                "Game phases" to 3,
                "Special moves" to 4,
                "Goals" to 3,
                "Puzzle length" to 4,
                "Source game" to 3,
            ),
            sections.map { it.group.title to it.themes.size },
        )
        assertEquals(ThemeCatalogue.all, sections.flatMap { it.themes })
    }

    @Test
    fun `some themes, as a spot check`() {
        assertEquals(
            Theme("mateIn2", "Mate in 2", "Give checkmate in two moves.", ThemeGroup.CHECKMATES),
            ThemeCatalogue.theme("mateIn2"),
        )
        assertEquals("Fork", ThemeCatalogue.theme("fork").name)
        assertEquals(ThemeGroup.TACTICAL_MOTIFS, ThemeCatalogue.theme("fork").group)
        assertEquals("X-ray attack", ThemeCatalogue.theme("xRayAttack").name)
        assertEquals("Attacking f2 or f7", ThemeCatalogue.theme("attackingF2F7").name)
        assertEquals("Vuković mate", ThemeCatalogue.theme("vukovicMate").name)
        assertEquals(ThemeGroup.MATE_PATTERNS, ThemeCatalogue.theme("smotheredMate").group)
        // "endgame" is a phase of the game; the kinds of endgame have a group of their own.
        assertEquals(ThemeGroup.GAME_PHASES, ThemeCatalogue.theme("endgame").group)
        assertEquals(ThemeGroup.ENDGAMES, ThemeCatalogue.theme("rookEndgame").group)
        assertEquals(ThemeGroup.SOURCE_GAME, ThemeCatalogue.theme("superGM").group)
    }

    @Test
    fun `the mate in N themes are in order`() {
        val checkmates = ThemeCatalogue.sections().single { it.group == ThemeGroup.CHECKMATES }

        assertEquals(listOf("mate", "mateIn1", "mateIn2", "mateIn3", "mateIn4", "mateIn5"), checkmates.themes.map { it.tag })
    }

    @Test
    fun `an unknown tag gets a name made from the tag and goes to Other`() {
        assertEquals(Theme("mateIn6", "Mate in 6", "", ThemeGroup.OTHER), ThemeCatalogue.theme("mateIn6"))
        assertEquals("Some new theme", ThemeCatalogue.theme("someNewTheme").name)
        assertEquals("Hyper GM", ThemeCatalogue.theme("hyperGM").name)
        assertEquals("With underscores", ThemeCatalogue.theme("with_underscores").name)
        assertEquals("Plain", ThemeCatalogue.theme("plain").name)
        assertTrue(ThemeCatalogue.theme("").name.isNotBlank())
    }

    @Test
    fun `only the tags that are asked for are listed, unknown ones last under Other`() {
        val sections = ThemeCatalogue.sections(listOf("zebraMate", "mateIn2", "fork", "pin", "brandNewTheme", "fork"))

        assertEquals(
            listOf(
                ThemeGroup.TACTICAL_MOTIFS to listOf("Fork", "Pin"),
                ThemeGroup.CHECKMATES to listOf("Mate in 2"),
                ThemeGroup.OTHER to listOf("Brand new theme", "Zebra mate"),
            ),
            sections.map { section -> section.group to section.themes.map { it.name } },
        )
    }

    @Test
    fun `no tags give no sections`() {
        assertEquals(emptyList(), ThemeCatalogue.sections(emptyList()))
    }
}

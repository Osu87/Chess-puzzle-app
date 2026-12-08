package io.github.osu87.chesspuzzles.core.themes

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TagSearchTest {

    /** Everything in the starter set, with its puzzle counts. */
    private val search = TagSearch(
        themes = ThemeCatalogue.sections(StarterSetTags.themes.keys).flatMap { it.themes },
        openings = OpeningCatalogue.families(StarterSetTags.openings).flatMap { listOf(it.family) + it.variations },
        puzzleCounts = StarterSetTags.themes + StarterSetTags.openingCounts,
    )

    private fun tags(query: String, limit: Int = TagSearch.DEFAULT_LIMIT) = search.search(query, limit).map { it.tag }
    private fun best(query: String) = tags(query).firstOrNull()

    @Test
    fun `finds a theme and an opening by name`() {
        assertEquals("fork", best("fork"))
        assertEquals("zugzwang", best("zugzwang"))
        assertEquals("Sicilian_Defense_Najdorf_Variation", best("najdorf"))
        assertEquals("Ruy_Lopez", best("ruy lopez"))
    }

    @Test
    fun `a hit is the theme or the opening itself`() {
        val theme = search.search("smothered").first()
        val opening = search.search("najdorf").first()

        assertEquals(SearchHit.ThemeHit(ThemeCatalogue.theme("smotheredMate")), theme)
        assertEquals(
            SearchHit.OpeningHit(OpeningCatalogue.opening("Sicilian_Defense_Najdorf_Variation", "Sicilian_Defense")),
            opening,
        )
    }

    @Test
    fun `capitals do not matter`() {
        assertEquals("Sicilian_Defense_Najdorf_Variation", best("NAJDORF"))
        assertEquals("fork", best("FoRk"))
        assertEquals("superGM", best("super gm"))
    }

    @Test
    fun `accents do not matter`() {
        assertEquals("Grunfeld_Defense", best("grünfeld"))
        assertEquals("Grunfeld_Defense", best("Grunfeld"))
        assertEquals("vukovicMate", best("vukovic"))
        assertEquals("vukovicMate", best("Vuković"))
        assertEquals("Reti_Opening", best("Réti"))
        assertEquals("Benko_Gambit_Declined_Hjrring_Countergambit", best("hjrring"))
    }

    @Test
    fun `apostrophes do not matter`() {
        for (query in listOf("king's gambit", "kings gambit", "king gambit", "KING’S GAMBIT", "kings  gambit!")) {
            assertEquals("Kings_Gambit", best(query), query)
        }
        assertEquals("anastasiaMate", best("anastasias"))
        assertEquals("anastasiaMate", best("anastasia's mate"))
        assertEquals("Sicilian_Defense_OKelly_Variation", best("o'kelly"))
        assertEquals("Sicilian_Defense_OKelly_Variation", best("okelly"))
        assertEquals("Sicilian_Defense_OKelly_Variation", best("kelly"))
        assertEquals("Vant_Kruijs_Opening", best("van't kruijs"))
        assertEquals("Vant_Kruijs_Opening", best("vant kruijs"))
    }

    @Test
    fun `hyphens do not matter`() {
        for (query in listOf("caro-kann", "caro kann", "carokann", "Caro–Kann", "caro k", "kann")) {
            assertEquals("Caro-Kann_Defense", best(query), query)
        }
        for (query in listOf("x-ray", "xray", "x ray", "x-ray attack")) {
            assertEquals("xRayAttack", best(query), query)
        }
        assertEquals("oneMove", best("one move"))
        assertEquals("oneMove", best("one-move"))
    }

    @Test
    fun `other punctuation separates words`() {
        assertEquals("Sicilian_Defense_Najdorf_Variation", best("sicilian defense: najdorf"))
        assertEquals("Sicilian_Defense_Najdorf_Variation", best("najdorf,sicilian"))
        assertEquals("St_George_Defense", best("st. george"))
        assertEquals("St_George_Defense", best("st george"))
    }

    @Test
    fun `the start of a word is enough`() {
        assertEquals("Sicilian_Defense_Najdorf_Variation", best("naj"))
        assertEquals("zugzwang", best("zug"))
        assertEquals("smotheredMate", best("smoth"))
        assertEquals("Sicilian_Defense", best("sic"))
    }

    @Test
    fun `the middle of a word is not enough`() {
        assertEquals(emptyList(), tags("jdorf"))
        assertEquals(emptyList(), tags("ugzwang"))
        assertTrue("Sicilian_Defense_Najdorf_Variation" !in tags("dorf"))
    }

    @Test
    fun `every word of the query has to match`() {
        assertEquals("mateIn2", best("mate 2"))
        assertEquals("mateIn2", best("2 mate"))
        assertEquals("backRankMate", best("back mate"))
        assertEquals(emptyList(), tags("najdorf fork"))
        assertEquals(emptyList(), tags("sicilian zzz"))
    }

    @Test
    fun `a variation is found with words of its family`() {
        assertEquals("Sicilian_Defense_Najdorf_Variation", best("sic naj"))
        assertEquals("Sicilian_Defense_Najdorf_Variation", best("sicilian defense najdorf variation"))
        assertEquals("French_Defense_Tarrasch_Variation", best("french tarr"))
        assertEquals("Kings_Gambit_Accepted_Bishops_Gambit", best("kings gambit accepted bishop"))
    }

    @Test
    fun `a theme is found by the words of its tag`() {
        assertEquals("mate", best("mate"))
        assertEquals("capturingDefender", best("capturing"))
        assertEquals("oneMove", best("onemove"))
    }

    @Test
    fun `a name that is exactly the query comes first`() {
        assertEquals("pin", best("pin")) // before "Sicilian Defense: Pin Variation"
        assertTrue("Sicilian_Defense_Pin_Variation" in tags("pin"))
        assertEquals("opening", best("opening")) // before every "... Opening"
        assertEquals("endgame", best("endgame")) // before "Pawn endgame" and the others
        assertEquals("Queens_Gambit", best("queens gambit")) // before "Queen's Gambit Accepted"
        assertEquals("promotion", best("promotion")) // before "Underpromotion", found through its tag
    }

    @Test
    fun `a family whose name begins with the query comes before a variation that is named exactly so`() {
        // "Pterodactyl Defense: Sicilian" is a variation called just "Sicilian".
        val sicilian = tags("sicilian")

        assertEquals("Sicilian_Defense", sicilian.first())
        assertTrue("Pterodactyl_Defense_Sicilian" in sicilian)
        // The family before the more common variation "French Defense: Tarrasch Variation".
        assertEquals(listOf("Tarrasch_Defense", "French_Defense_Tarrasch_Variation"), tags("tarrasch").take(2))
    }

    @Test
    fun `part of a hyphenated word is not the whole name`() {
        // "Indian Defense: Anti-Grunfeld" is found, but it is not "Grunfeld".
        val grunfeld = tags("grunfeld", limit = 500)

        assertEquals("Grunfeld_Defense", grunfeld.first())
        assertTrue("Indian_Defense_Anti-Grunfeld" in grunfeld)
        assertTrue("Neo-Grunfeld_Defense" in grunfeld)
    }

    @Test
    fun `names that begin with the query come before names that only contain it`() {
        val mate = tags("mate")
        val beginning = listOf("mateIn1", "mateIn2", "mateIn3", "mateIn4", "mateIn5")

        assertEquals("mate", mate.first())
        assertEquals(beginning.toSet(), mate.subList(1, 6).toSet())
        assertTrue(mate.indexOf("backRankMate") > 5)
        assertTrue(mate.indexOf("smotheredMate") > 5)
    }

    @Test
    fun `a family comes before its variations`() {
        val sicilian = tags("sicilian", limit = 500)

        assertEquals("Sicilian_Defense", sicilian.first())
        assertTrue(sicilian.indexOf("Sicilian_Defense") < sicilian.indexOf("Sicilian_Defense_Najdorf_Variation"))
        // An opening that has the word in its own name comes before one that only has it in its family's.
        val francoSicilian = sicilian.indexOf("French_Defense_Franco-Sicilian_Defense")
        assertTrue(francoSicilian in 1 until sicilian.indexOf("Sicilian_Defense_Najdorf_Variation"))
        assertEquals("Caro-Kann_Defense", best("caro"))
        assertEquals("Italian_Game", best("italian"))
    }

    @Test
    fun `whole words come before beginnings of words`() {
        val king = tags("king", limit = 500)

        // "King's Gambit" has the word "king"; "Kingside attack" only begins with it.
        assertTrue(king.indexOf("Kings_Gambit") < king.indexOf("kingsideAttack"))
    }

    @Test
    fun `of two equally good matches the one with more puzzles comes first`() {
        val themes = listOf("alphaMate", "betaMate").map { ThemeCatalogue.theme(it) }

        val alphaCommon = TagSearch(themes, emptyList(), mapOf("alphaMate" to 50, "betaMate" to 5))
        val betaCommon = TagSearch(themes, emptyList(), mapOf("alphaMate" to 5, "betaMate" to 50))
        val unknown = TagSearch(themes, emptyList())

        assertEquals(listOf("alphaMate", "betaMate"), alphaCommon.search("mate").map { it.tag })
        assertEquals(listOf("betaMate", "alphaMate"), betaCommon.search("mate").map { it.tag })
        // Without counts: shorter names first, then the alphabet.
        assertEquals(listOf("betaMate", "alphaMate"), unknown.search("mate").map { it.tag })
    }

    @Test
    fun `no more results than the limit`() {
        assertEquals(TagSearch.DEFAULT_LIMIT, tags("defense").size)
        assertEquals(3, tags("defense", limit = 3).size)
        assertEquals(tags("defense").take(3), tags("defense", limit = 3))
        assertEquals(emptyList(), tags("defense", limit = 0))
    }

    @Test
    fun `a query without letters or digits finds nothing`() {
        assertEquals(emptyList(), tags(""))
        assertEquals(emptyList(), tags("   "))
        assertEquals(emptyList(), tags("?!-'"))
    }

    @Test
    fun `a query that matches nothing finds nothing`() {
        assertEquals(emptyList(), tags("qqqq"))
    }

    @Test
    fun `every theme and opening of the starter set is found by its own name`() {
        for (theme in ThemeCatalogue.all) {
            assertEquals(theme.tag, best(theme.name), "searching for '${theme.name}'")
        }
        for (family in OpeningCatalogue.families(StarterSetTags.openings)) {
            assertEquals(family.family.tag, best(family.family.name), "searching for '${family.family.name}'")
            for (variation in family.variations) {
                // Compared without capitals: the starter set has two tags that differ only in those
                // (Neo-Grunfeld Defense, "Ultra-Delayed" and "Ultra-delayed" Exchange Variation).
                val found = best(variation.fullName)
                assertEquals(variation.tag.lowercase(), found?.lowercase(), "searching for '${variation.fullName}'")
            }
        }
    }

    @Test
    fun `a variation is found by its own name too`() {
        for (family in OpeningCatalogue.families(StarterSetTags.openings)) {
            for (variation in family.variations) {
                assertTrue(variation.tag in tags(variation.name, limit = 500), "searching for '${variation.name}'")
            }
        }
    }

    @Test
    fun `text is compared without capitals and accents`() {
        assertEquals("grunfeld", TagSearch.fold("Grünfeld"))
        assertEquals("vukovic", TagSearch.fold("Vuković"))
        assertEquals("reti", TagSearch.fold("RÉTI"))
        assertEquals("hjorring", TagSearch.fold("Hjørring"))
        assertEquals("strasse", TagSearch.fold("Straße"))
        assertEquals("samisch", TagSearch.fold("Sämisch"))
        assertEquals("mate in 2", TagSearch.fold("Mate in 2"))
    }
}

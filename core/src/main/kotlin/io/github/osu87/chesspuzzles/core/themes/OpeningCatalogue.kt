package io.github.osu87.chesspuzzles.core.themes

/**
 * An opening row as the puzzle database stores it (table `tags`, kind `opening`).
 *
 * @property tag The opening tag, such as `Sicilian_Defense_Najdorf_Variation`.
 * @property family The tag of the family the database files it under, such as `Sicilian_Defense`.
 *   A family's own row has `family` equal to `tag`.
 */
data class OpeningTag(
    val tag: String,
    val family: String,
)

/**
 * An opening, ready to show. It is either a family ("Sicilian Defense") or one variation of a
 * family ("Najdorf Variation").
 *
 * @property tag The opening tag as stored in the puzzle database.
 * @property familyTag The tag of its family. Equal to [tag] for a family.
 * @property name The name to show under its family's heading: for a variation the name without
 *   the family ("Najdorf Variation"), for a family the family's name.
 * @property familyName The name of the family ("Sicilian Defense").
 */
data class Opening(
    val tag: String,
    val familyTag: String,
    val name: String,
    val familyName: String,
) {
    /** True for a family, false for a variation. */
    val isFamily: Boolean get() = tag == familyTag

    /** The name to show on its own: "Sicilian Defense: Najdorf Variation", or just the family's name. */
    val fullName: String get() = if (isFamily) familyName else "$familyName: $name"
}

/**
 * An opening family and its variations.
 *
 * @property family The family itself. Picking its tag gives puzzles from all of its variations.
 * @property variations Its variations by name, with "Other variations" last.
 */
data class OpeningFamily(
    val family: Opening,
    val variations: List<Opening>,
)

/**
 * Display names and family grouping for the opening tags of the puzzle database.
 *
 * An opening's family always comes from the data ([OpeningTag.family]) and is never guessed from
 * the tag, because one family's tag can be the start of another's (`Kings_Gambit`,
 * `Kings_Gambit_Accepted`).
 */
object OpeningCatalogue {

    /**
     * A readable name for an opening tag, or for a piece of one: underscores become spaces and
     * possessives get their apostrophe back where that is certain (`Kings_Gambit` → "King's
     * Gambit", `Queens_Pawn_Game` → "Queen's Pawn Game", `Petrovs_Defense` → "Petrov's Defense").
     * Words it isn't sure about stay as they are (`Four_Knights_Game` → "Four Knights Game",
     * `Mieses_Opening` → "Mieses Opening"). The result is never empty.
     *
     * The Lichess tags have no accents and this doesn't restore them (`Grunfeld_Defense` →
     * "Grunfeld Defense").
     */
    fun displayName(tag: String): String {
        val words = tag.split('_').filter { it.isNotEmpty() }
        if (words.isEmpty()) return tag.ifBlank { "Unnamed opening" }
        return words.indices.joinToString(" ") { displayWord(words[it], words.getOrNull(it - 1)) }
    }

    /**
     * The opening for one tag and the family the database gives for it.
     *
     * A variation's [Opening.name] is its tag without the family's tag in front. If the tag doesn't
     * start with the family's tag, the whole tag is used.
     */
    fun opening(tag: String, familyTag: String): Opening {
        val family = familyTag.ifBlank { tag }
        val familyName = displayName(family)
        val prefix = family + "_"
        val name = when {
            tag == family -> familyName
            tag.startsWith(prefix) && tag.length > prefix.length -> displayName(tag.substring(prefix.length))
            else -> displayName(tag)
        }
        return Opening(tag = tag, familyTag = family, name = name, familyName = familyName)
    }

    /**
     * The given openings grouped by family for the opening list: families by name, and within a
     * family its variations by name with "Other variations" last. A family appears even when only
     * its variations are given.
     *
     * @param openings The opening rows of the puzzle database.
     */
    fun families(openings: Collection<OpeningTag>): List<OpeningFamily> {
        val variationsByFamily = LinkedHashMap<String, MutableList<Opening>>()
        for (row in openings.toSet()) {
            val opening = opening(row.tag, row.family)
            val variations = variationsByFamily.getOrPut(opening.familyTag) { ArrayList() }
            if (!opening.isFamily) variations.add(opening)
        }
        return variationsByFamily
            .map { (familyTag, variations) ->
                OpeningFamily(
                    family = opening(familyTag, familyTag),
                    variations = variations.sortedWith(VARIATION_ORDER),
                )
            }
            .sortedWith(compareBy({ it.family.name.lowercase() }, { it.family.tag }))
    }

    private fun displayWord(word: String, previous: String?): String = when {
        word == "Knights" -> if (previous == "Kings" || previous == "Queens") "Knight's" else word
        word == "Bishops" -> if (previous in COUNT_WORDS) word else "Bishop's"
        word == "St" -> "St."
        word == "Vant" -> "Van't"
        IRISH_NAME.matches(word) -> "O'" + word.substring(1)
        else -> POSSESSIVES[word] ?: word
    }

    /** Words that are always a possessive in an opening name. */
    private val POSSESSIVES = mapOf(
        "Kings" to "King's",
        "Queens" to "Queen's",
        "Anderssens" to "Anderssen's",
        "Beginners" to "Beginner's",
        "Birds" to "Bird's",
        "Blackmars" to "Blackmar's",
        "Fools" to "Fool's",
        "Froms" to "From's",
        "Gedults" to "Gedult's",
        "Gellers" to "Geller's",
        "Keenes" to "Keene's",
        "Lions" to "Lion's",
        "Mengarinis" to "Mengarini's",
        "Patricks" to "Patrick's",
        "Petrovs" to "Petrov's",
    )

    /** After one of these, "Bishops" is a plural ("Two Bishops"), not "Bishop's". */
    private val COUNT_WORDS = setOf("Two", "Three", "Four", "Five", "Six")

    /** `OKelly`, `OSullivan`: an O straight before another capital letter. */
    private val IRISH_NAME = Regex("O[A-Z][a-z].*")

    private const val OTHER_VARIATIONS_SUFFIX = "_Other_variations"

    private val VARIATION_ORDER: Comparator<Opening> =
        compareBy<Opening> { it.tag.endsWith(OTHER_VARIATIONS_SUFFIX) }
            .thenBy { it.name.lowercase() }
            .thenBy { it.tag }
}

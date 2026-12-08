package io.github.osu87.chesspuzzles.ui.practice

import io.github.osu87.chesspuzzles.core.themes.Opening
import io.github.osu87.chesspuzzles.core.themes.OpeningCatalogue
import io.github.osu87.chesspuzzles.core.themes.OpeningFamily
import io.github.osu87.chesspuzzles.core.themes.OpeningTag
import io.github.osu87.chesspuzzles.core.themes.SearchHit
import io.github.osu87.chesspuzzles.core.themes.TagSearch
import io.github.osu87.chesspuzzles.core.themes.Theme
import io.github.osu87.chesspuzzles.core.themes.ThemeCatalogue
import io.github.osu87.chesspuzzles.core.themes.ThemeSection
import io.github.osu87.chesspuzzles.data.puzzles.PracticeTag
import io.github.osu87.chesspuzzles.data.puzzles.TagKind
import io.github.osu87.chesspuzzles.data.puzzles.TagRow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Something the player can choose to practise.
 *
 * @property name What the list and the puzzle screen call it: "Fork", "Sicilian Defense: Najdorf
 *   Variation". In the opening list a variation shows [shortName] under its family instead.
 * @property shortName For a variation, its name without the family ("Najdorf Variation"); otherwise [name].
 */
data class PracticeChoice(
    val tag: PracticeTag,
    val name: String,
    val shortName: String,
    val puzzleCount: Int,
)

/** One line of the theme and opening list. [key] is unique within a list, for the lazy list. */
sealed interface PracticeRow {
    val key: String

    /** A theme group's heading. */
    data class GroupHeader(val title: String) : PracticeRow {
        override val key: String get() = "group:$title"
    }

    data class ThemeRow(val choice: PracticeChoice, val description: String) : PracticeRow {
        override val key: String get() = "theme:${choice.tag.name}"
    }

    /** An opening family: choosing it practises all its variations; it opens to show them. */
    data class FamilyRow(val choice: PracticeChoice, val variationCount: Int, val expanded: Boolean) : PracticeRow {
        override val key: String get() = "family:${choice.tag.name}"
    }

    data class VariationRow(val choice: PracticeChoice) : PracticeRow {
        override val key: String get() = "opening:${choice.tag.name}"
    }

    /** A search result, of either kind. */
    data class HitRow(val choice: PracticeChoice) : PracticeRow {
        override val key: String get() = "hit:${choice.tag.kind.code}:${choice.tag.name}"
    }
}

/**
 * The themes and openings of the puzzle database, ready for the practice screen: themes in their
 * groups ([ThemeCatalogue]), openings by family ([OpeningCatalogue], the family taken from the
 * database), each with its puzzle count, and the search box ([TagSearch]).
 *
 * Building one prepares everything (about 1,200 tags in the starter set), so build it once, off
 * the main thread ([PracticeCatalogueLoader]); after that every call is quick.
 *
 * @param rows The puzzle database's `tags` table.
 */
class PracticeCatalogue(rows: List<TagRow>) {

    private val counts: Map<PracticeTag, Int> = rows.associate { it.tag to it.puzzleCount }

    /** The themes, group by group. */
    val themeSections: List<ThemeSection> =
        ThemeCatalogue.sections(rows.filter { it.tag.kind == TagKind.THEME }.map { it.tag.name })

    /** The openings, family by family. */
    val families: List<OpeningFamily> = OpeningCatalogue.families(
        rows.filter { it.tag.kind == TagKind.OPENING }.map { OpeningTag(it.tag.name, it.family ?: it.tag.name) },
    )

    private val search = TagSearch(
        themes = themeSections.flatMap { it.themes },
        openings = families.flatMap { listOf(it.family) + it.variations },
        // TagSearch counts by name only; that just orders equally good matches.
        puzzleCounts = HashMap<String, Int>().also { map ->
            for ((tag, count) in counts) map[tag.name] = maxOf(count, map[tag.name] ?: 0)
        },
    )

    /** How many puzzles carry [tag]; 0 for a tag the database doesn't have. */
    fun count(tag: PracticeTag): Int = counts[tag] ?: 0

    fun choice(theme: Theme): PracticeChoice {
        val tag = PracticeTag(TagKind.THEME, theme.tag)
        return PracticeChoice(tag, theme.name, theme.name, count(tag))
    }

    fun choice(opening: Opening): PracticeChoice {
        val tag = PracticeTag(TagKind.OPENING, opening.tag)
        return PracticeChoice(tag, opening.fullName, opening.name, count(tag))
    }

    /** The theme list: each group's heading followed by its themes. */
    fun themeRows(): List<PracticeRow> = buildList {
        for (section in themeSections) {
            add(PracticeRow.GroupHeader(section.group.title))
            for (theme in section.themes) add(PracticeRow.ThemeRow(choice(theme), theme.description))
        }
    }

    /**
     * The opening list: every family, and under each family in [expanded] (family tags) its
     * variations.
     */
    fun openingRows(expanded: Set<String>): List<PracticeRow> = buildList {
        for (family in families) {
            val open = family.family.tag in expanded && family.variations.isNotEmpty()
            add(PracticeRow.FamilyRow(choice(family.family), family.variations.size, open))
            if (open) for (variation in family.variations) add(PracticeRow.VariationRow(choice(variation)))
        }
    }

    /** The themes and openings matching [query], best first; empty for a blank query. */
    fun search(query: String, limit: Int = TagSearch.DEFAULT_LIMIT): List<PracticeRow> =
        search.search(query, limit).map { hit ->
            PracticeRow.HitRow(
                when (hit) {
                    is SearchHit.ThemeHit -> choice(hit.theme)
                    is SearchHit.OpeningHit -> choice(hit.opening)
                },
            )
        }
}

/**
 * Builds the [PracticeCatalogue] once and keeps it for the rest of the app run. A failed build is
 * not kept, so asking again tries again.
 *
 * @param build Reads the tags and builds the catalogue; it should move off the main thread itself.
 */
class PracticeCatalogueLoader(private val build: suspend () -> PracticeCatalogue) {
    private val mutex = Mutex()

    @Volatile
    private var catalogue: PracticeCatalogue? = null

    suspend fun catalogue(): PracticeCatalogue =
        catalogue ?: mutex.withLock { catalogue ?: build().also { catalogue = it } }

    /** Forgets the catalogue, so the next [catalogue] reads it again (after a pack is installed or deleted). */
    fun invalidate() {
        catalogue = null
    }
}

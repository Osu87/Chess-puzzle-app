package io.github.osu87.chesspuzzles.ui.puzzle

import io.github.osu87.chesspuzzles.core.model.PuzzleOrigin
import io.github.osu87.chesspuzzles.core.themes.OpeningCatalogue
import io.github.osu87.chesspuzzles.core.themes.ThemeCatalogue
import io.github.osu87.chesspuzzles.data.puzzles.PracticeTag

/** Which puzzles a puzzle screen gives: what it says at the top, and how results are recorded. */
sealed interface PuzzleMode {
    val origin: PuzzleOrigin

    /** The tag recorded with each attempt ([io.github.osu87.chesspuzzles.core.model.PuzzleAttempt.originTag]). */
    val originTag: String? get() = null

    /** Normal puzzles near the player's rating. */
    data object Rated : PuzzleMode {
        override val origin get() = PuzzleOrigin.RATED
    }

    /**
     * Puzzles with one theme or opening, near the player's rating; they count for rating.
     *
     * @property label The theme's or opening's name, shown at the top.
     */
    data class Practice(val tag: PracticeTag, val label: String) : PuzzleMode {
        override val origin get() = PuzzleOrigin.THEME
        override val originTag: String get() = tag.name
    }

    /** Puzzles from the review list; they never change the rating. */
    data object Review : PuzzleMode {
        override val origin get() = PuzzleOrigin.REVIEW
    }
}

/** The names of a puzzle's tags, shown once it is over. */
object PuzzleTagsText {

    private val themeOrder: Map<String, Int> = ThemeCatalogue.all.withIndex().associate { it.value.tag to it.index }

    /** Theme names in the catalogue's order (tactics first), unknown tags last. */
    fun themes(tags: List<String>): List<String> =
        tags.distinct()
            .sortedWith(compareBy<String> { themeOrder[it] ?: Int.MAX_VALUE }.thenBy { it })
            .map { ThemeCatalogue.theme(it).name }

    /**
     * The opening's name from a puzzle's opening tags (family, then variation), or null when it has
     * none: "Sicilian Defense: Najdorf Variation".
     */
    fun opening(tags: List<String>): String? = when (tags.size) {
        0 -> null
        1 -> OpeningCatalogue.displayName(tags[0])
        else -> OpeningCatalogue.opening(tags[1], tags[0]).fullName
    }
}

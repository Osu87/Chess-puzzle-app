package io.github.osu87.chesspuzzles.core.themes

import java.text.Normalizer

/** One result of [TagSearch.search]: a theme or an opening. */
sealed interface SearchHit {
    /** The tag to practise: pass it to the puzzle picker. */
    val tag: String

    data class ThemeHit(val theme: Theme) : SearchHit {
        override val tag: String get() = theme.tag
    }

    data class OpeningHit(val opening: Opening) : SearchHit {
        override val tag: String get() = opening.tag
    }
}

/**
 * The search behind the search box of the theme and opening list.
 *
 * ```
 * val sections = ThemeCatalogue.sections(themeTags)
 * val families = OpeningCatalogue.families(openingRows)
 * val search = TagSearch(
 *     themes = sections.flatMap { it.themes },
 *     openings = families.flatMap { listOf(it.family) + it.variations },
 *     puzzleCounts = countsByTag,
 * )
 * search.search("sic naj")   // Sicilian Defense: Najdorf Variation
 * ```
 *
 * How it matches:
 * - Every word of the query must be the start of a word of the name: "naj" finds "Najdorf
 *   Variation", and "mate 2" finds "Mate in 2". For a variation the family's name counts too, so
 *   "sicilian naj" works. For a theme the words of its tag count too, so "mate" finds "Checkmate".
 * - Capitals and accents don't matter: "grünfeld" finds "Grunfeld Defense" and "vukovic" finds
 *   "Vuković mate".
 * - Apostrophes and hyphens don't matter: "kings gambit", "king's gambit", "caro kann",
 *   "caro-kann" and "carokann" all work. Other punctuation separates words.
 *
 * Best matches come first, in this order:
 * 1. themes and opening families whose name is the query ("pin" → Pin);
 * 2. themes and opening families whose name begins with the query ("sicilian" → Sicilian Defense);
 * 3. variations whose own name is the query;
 * 4. variations whose own name begins with the query ("najdorf" → Najdorf Variation);
 * 5. everything else that matches.
 *
 * Within each of these: matches in the name itself before matches that needed the family (or the
 * tag), whole words before beginnings of words, a match near the start of the name before a later
 * one, then tags with more puzzles, shorter names, and the alphabet.
 *
 * Building one prepares all names once; a search then only compares short strings, so it is fine
 * to search on every keystroke.
 *
 * @param themes The themes to search.
 * @param openings The openings to search: families and variations.
 * @param puzzleCounts Optional: the number of puzzles per tag, used only to put the more common of
 *   two equally good matches first.
 */
class TagSearch(
    themes: Collection<Theme>,
    openings: Collection<Opening>,
    puzzleCounts: Map<String, Int> = emptyMap(),
) {
    private val entries: List<Entry> =
        themes.map { theme ->
            val tagWords = words(themeTagWords(theme.tag).joinToString(" "))
            Entry(
                hit = SearchHit.ThemeHit(theme),
                isVariation = false,
                nameWords = words(theme.name),
                extraWords = tagWords,
                alternative = tagWords.compact(),
                puzzleCount = puzzleCounts[theme.tag] ?: 0,
                sortName = theme.name,
            )
        } + openings.map { opening ->
            val nameWords = words(opening.name)
            val familyWords = if (opening.isFamily) emptyList() else words(opening.familyName)
            Entry(
                hit = SearchHit.OpeningHit(opening),
                isVariation = !opening.isFamily,
                nameWords = nameWords,
                extraWords = familyWords,
                alternative = (familyWords + nameWords).compact(),
                puzzleCount = puzzleCounts[opening.tag] ?: 0,
                sortName = opening.fullName,
            )
        }

    /**
     * The themes and openings that match [query], best match first.
     *
     * @param limit The most results to return.
     * @return An empty list when the query has no letters or digits, or nothing matches.
     */
    fun search(query: String, limit: Int = DEFAULT_LIMIT): List<SearchHit> {
        val tokens = words(query).map { it.joined }
        if (tokens.isEmpty() || limit <= 0) return emptyList()
        return entries
            .mapNotNull { entry -> rank(entry, tokens)?.let { entry to it } }
            .sortedWith(compareBy<Pair<Entry, Rank>> { it.second }.thenBy(BY_NAME) { it.first })
            .take(limit)
            .map { it.first.hit }
    }

    /** How well [entry] matches the query words, or `null` when it doesn't match. */
    private fun rank(entry: Entry, tokens: List<String>): Rank? {
        val name = entry.nameWords
        var matchedOutsideName = 0
        var wholeWords = 0
        var firstPosition = Int.MAX_VALUE
        for (token in tokens) {
            val inName = name.match(token)
            if (inName != null) {
                if (inName.wholeWord) wholeWords++
                if (inName.position < firstPosition) firstPosition = inName.position
            } else {
                entry.extraWords.match(token) ?: return null
                matchedOutsideName++
            }
        }

        // "Is the name the query?" and "does the name begin with the query?", asked two ways: word
        // by word ("king g" begins "King's Gambit") and with the spaces taken out ("caro kann"
        // begins "Caro-Kann Defense").
        val query = tokens.joinToString("")
        val isName = query == entry.compactName || query == entry.alternative ||
            (tokens.size == name.size && tokens.indices.all { name[it].sameAs(tokens[it]) })
        val beginsName = entry.compactName.startsWith(query) ||
            (tokens.size <= name.size && tokens.indices.all { name[it].joined.startsWith(tokens[it]) })
        val group = when {
            isName -> if (entry.isVariation) 2 else 0
            beginsName -> if (entry.isVariation) 3 else 1
            else -> 4
        }
        return Rank(group, matchedOutsideName, wholeWords, firstPosition, entry.puzzleCount, entry.compactName.length)
    }

    /** A word of a name, in the forms a query word may match. */
    private class Word(
        /** The word without accents, capitals, apostrophes and hyphens: "caro-kann" → "carokann". */
        val joined: String,
        /** For a word with apostrophes or hyphens, also its pieces of two letters or more: "caro", "kann". */
        val pieces: List<String>,
        /** For a possessive, the word without its 's: "king's" → "king". */
        val stem: String?,
    ) {
        /** Whether a word of the query is the start of this word or of one of its pieces. */
        fun startsWith(token: String) = joined.startsWith(token) || pieces.any { it.startsWith(token) }

        /** Whether a word of the query is this word or one of its pieces. */
        fun contains(token: String) = joined == token || token in pieces

        /** Whether a word of the query is this very word: "kings" and "king" are both "King's". */
        fun sameAs(token: String) = joined == token || stem == token
    }

    private class Match(val position: Int, val wholeWord: Boolean)

    private class Entry(
        val hit: SearchHit,
        val isVariation: Boolean,
        val nameWords: List<Word>,
        /** Words that may match as well, but count for less: the family's name, or a theme's tag. */
        val extraWords: List<Word>,
        /** A second text that counts as the name: the full opening name, or a theme's tag. Without spaces. */
        val alternative: String,
        val puzzleCount: Int,
        val sortName: String,
    ) {
        /** The name without spaces. */
        val compactName: String = nameWords.compact()
    }

    /** How good a match is: compared field by field in the order of [ORDER]. */
    private class Rank(
        /** 0 to 4: the numbered list in the description of [TagSearch], minus one. */
        val group: Int,
        val matchedOutsideName: Int,
        val wholeWords: Int,
        val firstPosition: Int,
        val puzzleCount: Int,
        val nameLength: Int,
    ) : Comparable<Rank> {
        override fun compareTo(other: Rank): Int = ORDER.compare(this, other)

        private companion object {
            val ORDER: Comparator<Rank> = compareBy<Rank> { it.group }
                .thenBy { it.matchedOutsideName }
                .thenByDescending { it.wholeWords }
                .thenBy { it.firstPosition }
                .thenByDescending { it.puzzleCount }
                .thenBy { it.nameLength }
        }
    }

    companion object {
        /** The most results [search] returns unless told otherwise. */
        const val DEFAULT_LIMIT = 50

        private val BY_NAME: Comparator<Entry> = compareBy<Entry> { it.sortName.lowercase() }.thenBy { it.hit.tag }

        /** The apostrophe and the characters keyboards put in its place: curly quotes, backtick, acute accent. */
        private const val APOSTROPHES = "'’‘`´"

        /** The hyphen and the dashes keyboards put in its place. */
        private const val HYPHENS = "-‐‑‒–—"

        /** Characters that are dropped inside a word. */
        private const val JOINERS = APOSTROPHES + HYPHENS

        /** Letters that Unicode decomposition leaves whole, with the plain letters to compare them as. */
        private val PLAIN_LETTERS = mapOf(
            'ø' to "o", 'ł' to "l", 'đ' to "d", 'ð' to "d", 'þ' to "th", 'ß' to "ss", 'æ' to "ae", 'œ' to "oe", 'ı' to "i",
        )

        /** [text] in small letters without accents: "Grünfeld" → "grunfeld", "Vuković" → "vukovic". */
        internal fun fold(text: String): String {
            val decomposed = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            val folded = StringBuilder(decomposed.length)
            for (char in decomposed) {
                if (char.category == CharCategory.NON_SPACING_MARK) continue
                val plain = PLAIN_LETTERS[char]
                if (plain != null) folded.append(plain) else folded.append(char)
            }
            return folded.toString()
        }

        /** The words of [text], folded. Anything but a letter, a digit or a joiner separates words. */
        private fun words(text: String): List<Word> {
            val words = ArrayList<Word>()
            val current = StringBuilder()
            fun endWord() {
                val raw = current.toString()
                current.clear()
                val pieces = raw.split(*JOINERS.toCharArray()).filter { it.isNotEmpty() }
                if (pieces.isEmpty()) return
                val isPossessive = pieces.size > 1 && pieces.last() == "s" && raw[raw.length - 2] in APOSTROPHES
                words.add(
                    Word(
                        joined = pieces.joinToString(""),
                        pieces = if (pieces.size > 1) pieces.filter { it.length > 1 } else emptyList(),
                        stem = if (isPossessive) pieces.dropLast(1).joinToString("") else null,
                    ),
                )
            }
            for (char in fold(text)) {
                if (char.isLetterOrDigit() || char in JOINERS) current.append(char) else endWord()
            }
            endWord()
            return words
        }

        /** These words run together, without spaces. */
        private fun List<Word>.compact(): String = joinToString("") { it.joined }

        /** The first whole-word match of [token] in these words, or else the first word that starts with it. */
        private fun List<Word>.match(token: String): Match? {
            val whole = indexOfFirst { it.contains(token) }
            if (whole >= 0) return Match(whole, wholeWord = true)
            val start = indexOfFirst { it.startsWith(token) }
            return if (start >= 0) Match(start, wholeWord = false) else null
        }
    }
}

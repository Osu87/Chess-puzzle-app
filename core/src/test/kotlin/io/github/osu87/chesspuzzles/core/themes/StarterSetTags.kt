package io.github.osu87.chesspuzzles.core.themes

/**
 * The themes and openings of the starter puzzle set, read from the test resource
 * `starter_set_tags.json` that `build_starter_set.py` writes (one tag per line).
 */
internal object StarterSetTags {

    /** Theme tag → number of puzzles. */
    val themes: Map<String, Int>

    /** The opening rows: families and variations. */
    val openings: List<OpeningTag>

    /** Opening tag → number of puzzles. */
    val openingCounts: Map<String, Int>

    init {
        val themeLine = Regex("""\{"name": "([^"]+)", "count": (\d+)\}""")
        val openingLine = Regex("""\{"name": "([^"]+)", "family": "([^"]+)", "count": (\d+)\}""")
        val text = checkNotNull(javaClass.getResourceAsStream("/starter_set_tags.json")) {
            "starter_set_tags.json is missing from the test resources"
        }.bufferedReader(Charsets.UTF_8).use { it.readText() }

        themes = themeLine.findAll(text).associate { it.groupValues[1] to it.groupValues[2].toInt() }
        val openingRows = openingLine.findAll(text).toList()
        openings = openingRows.map { OpeningTag(tag = it.groupValues[1], family = it.groupValues[2]) }
        openingCounts = openingRows.associate { it.groupValues[1] to it.groupValues[3].toInt() }

        // Every line that names a tag must have been understood.
        val tagLines = text.lineSequence().count { "\"name\"" in it }
        check(tagLines == themes.size + openings.size) {
            "read ${themes.size} themes and ${openings.size} openings from $tagLines tag lines"
        }
    }

    val families: List<OpeningTag> get() = openings.filter { it.tag == it.family }
    val variations: List<OpeningTag> get() = openings.filter { it.tag != it.family }
}

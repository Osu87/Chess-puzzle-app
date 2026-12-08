package io.github.osu87.chesspuzzles.data.puzzles

/**
 * The two kinds of row in the puzzle database's `tags` table.
 *
 * @property code The word stored in the `kind` column.
 */
enum class TagKind(val code: String) {
    THEME("theme"),
    OPENING("opening"),
    ;

    companion object {
        /** The kind stored as [code], or null for a word this app doesn't know. */
        fun of(code: String): TagKind? = entries.firstOrNull { it.code == code }
    }
}

/**
 * A theme or opening to practise. The kind always travels with the name: the `tags` table is
 * unique on (kind, name), not on name, so a theme and an opening could share a name and must
 * still be told apart.
 *
 * @property name The tag exactly as stored, such as `fork` or `Sicilian_Defense`.
 */
data class PracticeTag(val kind: TagKind, val name: String)

/**
 * One row of the `tags` table.
 *
 * @property family For an opening, the tag of its family (a family's own row has itself); null for a theme.
 * @property puzzleCount How many puzzles carry the tag.
 */
data class TagRow(
    val tag: PracticeTag,
    val family: String?,
    val puzzleCount: Int,
)

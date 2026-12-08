package io.github.osu87.chesspuzzles.core.picker

/**
 * What [PuzzlePicker] needs from the puzzle database. The app implements this on top of the
 * read-only SQLite file; the picker never sees more of a puzzle than its id.
 *
 * In every method `tag` is one theme tag (`fork`) or one opening tag, family or variation
 * (`Sicilian_Defense`, `Sicilian_Defense_Najdorf_Variation`), exactly as stored in the database.
 * `null` means all puzzles. A tag the database doesn't know simply has no puzzles.
 *
 * Rating ranges are inclusive at both ends (`rating BETWEEN first AND last`) and are never empty.
 *
 * The picker is exact as long as [ratingBounds] and [allIds] are: it can never repeat a puzzle or
 * skip one. [randomIds] only makes the usual pick fast.
 */
interface PuzzleSource {

    /**
     * The lowest and highest rating among the puzzles with [tag], or `null` when there are none.
     *
     * SQL: `SELECT MIN(rating), MAX(rating)` over the puzzles (or over the tag's rows).
     */
    fun ratingBounds(tag: String?): IntRange?

    /**
     * Up to [limit] different puzzle ids, chosen at random among the puzzles with [tag] rated in
     * [ratings]. Fewer than [limit] (or none) when the range holds fewer puzzles. Every puzzle in
     * the range should have the same chance, or the pick is not evenly random.
     *
     * SQL: `... WHERE rating BETWEEN ? AND ? ORDER BY RANDOM() LIMIT ?`.
     */
    fun randomIds(ratings: IntRange, tag: String?, limit: Int): List<String>

    /**
     * The ids of **all** puzzles with [tag] rated in [ratings], in any order.
     *
     * The picker only asks for this when a random sample of the range turned up nothing new, and
     * then only for the part of the range it has not checked yet: the starting range once, and
     * after that one strip of at most the widening step (100 rating points) on each side.
     *
     * SQL: `SELECT puzzle_id ... WHERE rating BETWEEN ? AND ?`.
     */
    fun allIds(ratings: IntRange, tag: String?): List<String>
}

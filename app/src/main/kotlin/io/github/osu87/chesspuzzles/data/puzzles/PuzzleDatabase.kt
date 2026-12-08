package io.github.osu87.chesspuzzles.data.puzzles

import io.github.osu87.chesspuzzles.core.model.Puzzle
import io.github.osu87.chesspuzzles.core.picker.PuzzleSource

/**
 * Where the app's puzzles come from: what [io.github.osu87.chesspuzzles.core.picker.PuzzlePicker]
 * needs to choose one, and loading the one it chose.
 *
 * Today there is one, the starter set shipped in the app ([SqlitePuzzleDatabase]). Downloaded
 * puzzle packs (v0.8.0) are further files with the same schema; joining several into one
 * [PuzzleDatabase] is then a matter of answering each query from every file.
 *
 * Every method reads the disk: call them off the main thread.
 */
interface PuzzleDatabase : PuzzleSource {

    /** The puzzle with this Lichess id, or `null` if the database doesn't have it. */
    fun puzzle(id: String): Puzzle?

    /** Every row of the `tags` table: all themes and openings, with their puzzle counts. */
    fun tags(): List<TagRow>

    /**
     * This database as a [PuzzleSource] whose `tag` arguments are tags of [kind] only. Practising
     * goes through this, so that a theme and an opening with the same name are never mixed up;
     * the plain [PuzzleSource] methods of this interface match a name of either kind.
     */
    fun source(kind: TagKind): PuzzleSource
}

package io.github.osu87.chesspuzzles.data.puzzles

import io.github.osu87.chesspuzzles.core.model.Puzzle

/**
 * Turns the text columns of a row of the `puzzles` table (see CLAUDE.md, "Puzzle data") into a
 * [Puzzle]. Kept apart from the SQLite code so that it can be tested on the PC.
 */
internal object PuzzleRows {

    /** What the starter database strips from the front of every `game_url`. */
    const val DEFAULT_GAME_URL_PREFIX = "https://lichess.org/"

    /** The columns, in the order [SqlitePuzzleDatabase] selects them. */
    const val COLUMNS =
        "puzzle_id, fen, moves, rating, rating_deviation, popularity, nb_plays, themes, opening_tags, game_url"

    fun puzzle(
        id: String,
        fen: String,
        moves: String,
        rating: Int,
        ratingDeviation: Int,
        popularity: Int,
        plays: Int,
        themes: String,
        openingTags: String,
        gameUrl: String,
        gameUrlPrefix: String,
    ): Puzzle = Puzzle(
        id = id,
        fen = fen,
        moves = words(moves),
        rating = rating,
        ratingDeviation = ratingDeviation,
        popularity = popularity,
        plays = plays,
        themes = words(themes),
        openingTags = words(openingTags),
        gameUrl = fullGameUrl(gameUrl, gameUrlPrefix),
    )

    /** The stored game URL with its prefix put back. One that is already complete is left alone. */
    fun fullGameUrl(stored: String, prefix: String): String =
        if (stored.isEmpty() || stored.startsWith("https://") || stored.startsWith("http://")) stored else prefix + stored

    /** Space-separated words, none empty. */
    fun words(text: String): List<String> = text.split(' ').filter { it.isNotEmpty() }
}

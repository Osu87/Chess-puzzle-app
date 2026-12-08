package io.github.osu87.chesspuzzles.data.puzzles

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import io.github.osu87.chesspuzzles.core.model.Puzzle
import java.io.Closeable
import java.io.File

/**
 * A puzzle database file (the starter set, later a downloaded pack), opened read-only with plain
 * [SQLiteDatabase]: never Room and never WAL, as CLAUDE.md says. The schema is the starter
 * database's: `puzzles`, `tags`, `puzzle_tags` and `meta`.
 *
 * Queries stay within what Android 8.0's SQLite has: no window functions.
 */
class SqlitePuzzleDatabase private constructor(private val db: SQLiteDatabase) : PuzzleDatabase, Closeable {

    /** What the file strips from the front of every `game_url`, from its `meta` table. */
    private val gameUrlPrefix: String =
        db.rawQuery("SELECT value FROM meta WHERE key = 'game_url_prefix'", null).use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        } ?: PuzzleRows.DEFAULT_GAME_URL_PREFIX

    override fun ratingBounds(tag: String?): IntRange? {
        val (sql, args) = if (tag == null) {
            "SELECT MIN(rating), MAX(rating) FROM puzzles" to null
        } else {
            "SELECT MIN(rating), MAX(rating) FROM puzzle_tags WHERE tag_id IN ($TAG_IDS)" to arrayOf(tag)
        }
        return db.rawQuery(sql, args).use { cursor ->
            if (!cursor.moveToFirst() || cursor.isNull(0)) null else cursor.getInt(0)..cursor.getInt(1)
        }
    }

    override fun randomIds(ratings: IntRange, tag: String?, limit: Int): List<String> {
        if (ratings.isEmpty() || limit <= 0) return emptyList()
        // The numbers are Ints, so writing them into the SQL is safe; only the tag is text.
        val (sql, args) = if (tag == null) {
            "SELECT puzzle_id FROM puzzles WHERE rating BETWEEN ${ratings.first} AND ${ratings.last} " +
                "ORDER BY RANDOM() LIMIT $limit" to null
        } else {
            "SELECT puzzle_id FROM (${taggedIds(ratings)}) ORDER BY RANDOM() LIMIT $limit" to arrayOf(tag)
        }
        return db.rawQuery(sql, args).use { it.strings() }
    }

    override fun allIds(ratings: IntRange, tag: String?): List<String> {
        if (ratings.isEmpty()) return emptyList()
        val (sql, args) = if (tag == null) {
            "SELECT puzzle_id FROM puzzles WHERE rating BETWEEN ${ratings.first} AND ${ratings.last}" to null
        } else {
            taggedIds(ratings) to arrayOf(tag)
        }
        return db.rawQuery(sql, args).use { it.strings() }
    }

    override fun puzzle(id: String): Puzzle? =
        db.rawQuery("SELECT ${PuzzleRows.COLUMNS} FROM puzzles WHERE puzzle_id = ?", arrayOf(id)).use { cursor ->
            if (!cursor.moveToFirst()) {
                null
            } else {
                PuzzleRows.puzzle(
                    id = cursor.getString(0),
                    fen = cursor.getString(1),
                    moves = cursor.getString(2),
                    rating = cursor.getInt(3),
                    ratingDeviation = cursor.getInt(4),
                    popularity = cursor.getInt(5),
                    plays = cursor.getInt(6),
                    themes = cursor.getString(7),
                    openingTags = cursor.getString(8) ?: "",
                    gameUrl = cursor.getString(9),
                    gameUrlPrefix = gameUrlPrefix,
                )
            }
        }

    override fun close() = db.close()

    /** The ids of the puzzles with the tag bound to the one `?`, rated in [ratings], each once. */
    private fun taggedIds(ratings: IntRange): String =
        "SELECT DISTINCT p.puzzle_id FROM puzzle_tags pt JOIN puzzles p ON p.id = pt.puzzle_rowid " +
            "WHERE pt.tag_id IN ($TAG_IDS) AND pt.rating BETWEEN ${ratings.first} AND ${ratings.last}"

    private fun Cursor.strings(): List<String> {
        val result = ArrayList<String>(count)
        while (moveToNext()) result += getString(0)
        return result
    }

    companion object {

        /** The `tags` rows of the tag bound to `?`: a theme, an opening family or a variation. */
        private const val TAG_IDS = "SELECT id FROM tags WHERE name = ?"

        /** Opens [file] read-only. */
        fun open(file: File): SqlitePuzzleDatabase = SqlitePuzzleDatabase(
            SQLiteDatabase.openDatabase(
                file.path,
                null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
            ),
        )
    }
}

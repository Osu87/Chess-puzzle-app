package io.github.osu87.chesspuzzles.data.puzzles

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import io.github.osu87.chesspuzzles.core.model.Puzzle
import io.github.osu87.chesspuzzles.data.packs.PackCheckException
import io.github.osu87.chesspuzzles.core.picker.PuzzleSource
import java.io.Closeable
import java.io.File

/**
 * A puzzle database file (the starter set or a downloaded pack), opened read-only with plain
 * [SQLiteDatabase]: never Room and never WAL, as CLAUDE.md says. The schema is the starter
 * database's: `puzzles`, `tags`, `puzzle_tags` and `meta`. Several files are joined into one
 * [PuzzleDatabase] by [CombinedPuzzleDatabase].
 *
 * Queries stay within what Android 8.0's SQLite has: no window functions.
 */
class SqlitePuzzleDatabase private constructor(private val db: SQLiteDatabase) : PuzzleDatabase, Closeable {

    /** What the file strips from the front of every `game_url`, from its `meta` table. */
    private val gameUrlPrefix: String =
        db.rawQuery("SELECT value FROM meta WHERE key = 'game_url_prefix'", null).use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        } ?: PuzzleRows.DEFAULT_GAME_URL_PREFIX

    override fun ratingBounds(tag: String?): IntRange? = ratingBounds(tag, kind = null)

    override fun randomIds(ratings: IntRange, tag: String?, limit: Int): List<String> =
        randomIds(ratings, tag, kind = null, limit = limit)

    override fun allIds(ratings: IntRange, tag: String?): List<String> = allIds(ratings, tag, kind = null)

    override fun source(kind: TagKind): PuzzleSource = object : PuzzleSource {
        override fun ratingBounds(tag: String?) = this@SqlitePuzzleDatabase.ratingBounds(tag, kind)
        override fun randomIds(ratings: IntRange, tag: String?, limit: Int) =
            this@SqlitePuzzleDatabase.randomIds(ratings, tag, kind, limit)
        override fun allIds(ratings: IntRange, tag: String?) = this@SqlitePuzzleDatabase.allIds(ratings, tag, kind)
    }

    override fun tags(): List<TagRow> =
        db.rawQuery("SELECT name, kind, family, puzzle_count FROM tags", null).use { cursor ->
            val rows = ArrayList<TagRow>(cursor.count)
            while (cursor.moveToNext()) {
                val kind = TagKind.of(cursor.getString(1)) ?: continue
                rows += TagRow(
                    tag = PracticeTag(kind, cursor.getString(0)),
                    family = if (cursor.isNull(2)) null else cursor.getString(2),
                    puzzleCount = cursor.getInt(3),
                )
            }
            rows
        }

    /** `PRAGMA user_version`: the schema version the file was written in. */
    val schemaVersion: Int get() = db.rawQuery("PRAGMA user_version", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    /** The value of [key] in the `meta` table, or null. */
    fun meta(key: String): String? =
        db.rawQuery("SELECT value FROM meta WHERE key = ?", arrayOf(key)).use { if (it.moveToFirst()) it.getString(0) else null }

    /** [kind] null: a tag of either kind with that name. */
    internal fun ratingBounds(tag: String?, kind: TagKind?): IntRange? {
        val (sql, args) = if (tag == null) {
            "SELECT MIN(rating), MAX(rating) FROM puzzles" to null
        } else {
            "SELECT MIN(rating), MAX(rating) FROM puzzle_tags WHERE tag_id IN (${tagIds(kind)})" to tagArgs(tag, kind)
        }
        return db.rawQuery(sql, args).use { cursor ->
            if (!cursor.moveToFirst() || cursor.isNull(0)) null else cursor.getInt(0)..cursor.getInt(1)
        }
    }

    /** How many puzzles with [tag] (of [kind], or of either kind if null) are rated in [ratings]. */
    internal fun count(ratings: IntRange, tag: String?, kind: TagKind?): Int {
        if (ratings.isEmpty()) return 0
        val (sql, args) = if (tag == null) {
            "SELECT COUNT(*) FROM puzzles WHERE rating BETWEEN ${ratings.first} AND ${ratings.last}" to null
        } else {
            "SELECT COUNT(DISTINCT puzzle_rowid) FROM puzzle_tags WHERE tag_id IN (${tagIds(kind)}) " +
                "AND rating BETWEEN ${ratings.first} AND ${ratings.last}" to tagArgs(tag, kind)
        }
        return db.rawQuery(sql, args).use { if (it.moveToFirst()) it.getInt(0) else 0 }
    }

    internal fun randomIds(ratings: IntRange, tag: String?, kind: TagKind?, limit: Int): List<String> {
        if (ratings.isEmpty() || limit <= 0) return emptyList()
        // The numbers are Ints, so writing them into the SQL is safe; only the tag is text.
        val (sql, args) = if (tag == null) {
            "SELECT puzzle_id FROM puzzles WHERE rating BETWEEN ${ratings.first} AND ${ratings.last} " +
                "ORDER BY RANDOM() LIMIT $limit" to null
        } else {
            "SELECT puzzle_id FROM (${taggedIds(ratings, kind)}) ORDER BY RANDOM() LIMIT $limit" to tagArgs(tag, kind)
        }
        return db.rawQuery(sql, args).use { it.strings() }
    }

    internal fun allIds(ratings: IntRange, tag: String?, kind: TagKind?): List<String> {
        if (ratings.isEmpty()) return emptyList()
        val (sql, args) = if (tag == null) {
            "SELECT puzzle_id FROM puzzles WHERE rating BETWEEN ${ratings.first} AND ${ratings.last}" to null
        } else {
            taggedIds(ratings, kind) to tagArgs(tag, kind)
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

    /** The ids of the puzzles with the tag bound by [tagArgs], rated in [ratings], each once. */
    private fun taggedIds(ratings: IntRange, kind: TagKind?): String =
        "SELECT DISTINCT p.puzzle_id FROM puzzle_tags pt JOIN puzzles p ON p.id = pt.puzzle_rowid " +
            "WHERE pt.tag_id IN (${tagIds(kind)}) AND pt.rating BETWEEN ${ratings.first} AND ${ratings.last}"

    /** The `tags` rows of one tag: by name, and by kind too unless [kind] is null. */
    private fun tagIds(kind: TagKind?): String = if (kind == null) TAG_IDS else TAG_IDS_OF_KIND

    private fun tagArgs(tag: String, kind: TagKind?): Array<String> =
        if (kind == null) arrayOf(tag) else arrayOf(tag, kind.code)

    private fun Cursor.strings(): List<String> {
        val result = ArrayList<String>(count)
        while (moveToNext()) result += getString(0)
        return result
    }

    companion object {

        /** The `tags` rows of the tag bound to `?`: a theme, an opening family or a variation. */
        private const val TAG_IDS = "SELECT id FROM tags WHERE name = ?"

        /** The `tags` row of the tag whose name and kind are bound to the two `?`. */
        private const val TAG_IDS_OF_KIND = "SELECT id FROM tags WHERE name = ? AND kind = ?"

        /** Opens [file] read-only. */
        fun open(file: File): SqlitePuzzleDatabase = SqlitePuzzleDatabase(
            SQLiteDatabase.openDatabase(
                file.path,
                null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
            ),
        )

        /**
         * Opens the downloaded pack [file] read-only and checks it is pack [packId] in a schema
         * this app reads (`PRAGMA user_version` from 1 to [maxSchemaVersion]) with the four tables.
         *
         * @throws PackCheckException (or an SQLite exception) saying what is wrong; the file is then closed.
         */
        fun openPack(file: File, packId: String, maxSchemaVersion: Int): SqlitePuzzleDatabase {
            val db = open(file)
            try {
                val version = db.schemaVersion
                if (version !in 1..maxSchemaVersion) {
                    throw PackCheckException("schema version $version, this app reads 1 to $maxSchemaVersion", newerSchema = version > maxSchemaVersion)
                }
                val found = db.meta("pack_id")
                if (found != packId) throw PackCheckException("the file is pack \"$found\", not \"$packId\"")
                // Every table the app reads must be there and readable.
                db.ratingBounds(null, null)
                db.tags()
                db.count(0..0, "x", TagKind.THEME)
                return db
            } catch (e: Exception) {
                db.close()
                throw e
            }
        }
    }
}

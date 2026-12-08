package io.github.osu87.chesspuzzles.data.packs

import android.database.sqlite.SQLiteDatabase
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream

/**
 * Small puzzle packs for the instrumented tests, in exactly the starter set's schema
 * (CLAUDE.md, "Puzzle data"), with the index entry that describes them.
 */
object TestPacks {

    /** A playable mate in one (from the opponent's move): Black plays Ka8, White mates with Rh8. */
    private const val FEN = "1k6/8/1K6/8/8/8/2Q5/7R b - - 0 1"
    private const val MOVES = "b8a8 h1h8"

    /** Ids no Lichess puzzle has (Lichess ids are five letters or digits). */
    fun ids(packId: String, count: Int) = List(count) { "zz$packId-$it" }

    /** The theme every puzzle of [packId] has, and nothing in the starter set does. */
    fun theme(packId: String) = "testTheme${packId.replace("-", "")}"

    class Built(val id: String, val raw: ByteArray, val gzipped: ByteArray, val puzzleIds: List<String>) {
        val sha256: String get() = sha256(raw)

        /** The index entry; change any field with the arguments. */
        fun entryJson(
            sha: String = sha256,
            schemaVersion: Int = 1,
            uncompressedSize: Long = raw.size.toLong(),
            file: String = "$id.sqlite.gz",
        ) = """
            {"id": "$id", "name": "Test pack $id", "description": "For tests", "puzzleCount": ${puzzleIds.size},
             "minRating": 1450, "maxRating": 1550, "schemaVersion": $schemaVersion, "file": "$file",
             "compressedSize": ${gzipped.size}, "uncompressedSize": $uncompressedSize, "sha256": "$sha"}
        """.trimIndent()
    }

    fun index(vararg entries: String) =
        """{"format": "chess-puzzles-packs", "formatVersion": 1, "packs": [${entries.joinToString(",")}]}"""

    /**
     * Pack [id] with [count] puzzles rated 1450 to 1550, built in [scratch]. With [padding] the file
     * gets a large meta value (random, so it doesn't compress), to make a download take a while.
     * [idsOf] gives the puzzles another pack's ids (to test a puzzle that is in two packs).
     */
    fun build(scratch: File, id: String, count: Int = 30, schemaVersion: Int = 1, padding: Int = 0, idsOf: String = id): Built {
        scratch.mkdirs()
        val file = File(scratch, "$id-build.sqlite")
        file.delete()
        File(file.path + "-journal").delete()
        val ids = ids(idsOf, count)
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL(
                "CREATE TABLE puzzles (id INTEGER PRIMARY KEY, puzzle_id TEXT NOT NULL UNIQUE, fen TEXT NOT NULL, " +
                    "moves TEXT NOT NULL, rating INTEGER NOT NULL, rating_deviation INTEGER NOT NULL, popularity INTEGER NOT NULL, " +
                    "nb_plays INTEGER NOT NULL, themes TEXT NOT NULL, opening_tags TEXT NOT NULL DEFAULT '', game_url TEXT NOT NULL)",
            )
            db.execSQL("CREATE INDEX idx_puzzles_rating ON puzzles(rating)")
            db.execSQL(
                "CREATE TABLE tags (id INTEGER PRIMARY KEY, name TEXT NOT NULL, kind TEXT NOT NULL, family TEXT, " +
                    "puzzle_count INTEGER NOT NULL, UNIQUE (kind, name))",
            )
            db.execSQL(
                "CREATE TABLE puzzle_tags (tag_id INTEGER NOT NULL, rating INTEGER NOT NULL, puzzle_rowid INTEGER NOT NULL, " +
                    "PRIMARY KEY (tag_id, rating, puzzle_rowid)) WITHOUT ROWID",
            )
            db.execSQL("CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL) WITHOUT ROWID")
            val theme = theme(id)
            db.execSQL("INSERT INTO tags VALUES (1, 'mateIn1', 'theme', NULL, $count), (2, '$theme', 'theme', NULL, $count)")
            ids.forEachIndexed { i, puzzleId ->
                val rating = 1450 + (i * 100) / maxOf(1, count - 1)
                db.execSQL(
                    "INSERT INTO puzzles VALUES (?, ?, ?, ?, ?, 80, 90, 1000, ?, '', ?)",
                    arrayOf<Any>(i + 1, puzzleId, FEN, MOVES, rating, "mateIn1 $theme", "test$i"),
                )
                db.execSQL("INSERT INTO puzzle_tags VALUES (1, $rating, ${i + 1}), (2, $rating, ${i + 1})")
            }
            val meta = mapOf(
                "schema_version" to "$schemaVersion",
                "pack_id" to id,
                "pack_name" to "Test pack $id",
                "pack_description" to "For tests",
                "puzzle_count" to "$count",
                "game_url_prefix" to "https://lichess.org/",
                "padding" to randomHex(padding),
            )
            for ((key, value) in meta) db.execSQL("INSERT INTO meta VALUES (?, ?)", arrayOf(key, value))
            db.version = schemaVersion
        }
        val raw = file.readBytes()
        file.delete()
        File(file.path + "-journal").delete()
        return Built(id, raw, gzip(raw), ids)
    }

    fun gzip(bytes: ByteArray): ByteArray = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(bytes) } }.toByteArray()

    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun randomHex(length: Int): String {
        val random = java.util.Random(length.toLong())
        return buildString(length) { repeat(length) { append("0123456789abcdef"[random.nextInt(16)]) } }
    }
}

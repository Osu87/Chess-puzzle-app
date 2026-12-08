package io.github.osu87.chesspuzzles.data.puzzles

import io.github.osu87.chesspuzzles.core.model.Puzzle
import io.github.osu87.chesspuzzles.core.picker.PuzzleSource
import java.io.Closeable
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write
import kotlin.random.Random

/**
 * The starter set and every installed puzzle pack as one [PuzzleDatabase]: each query is answered
 * from every file. This is the object the app hands out (`PuzzleDatabaseProvider`); packs come and
 * go while it is in use ([putPack], [removePack]), so it never changes identity.
 *
 * - A puzzle that is in two files counts once: ids are made distinct, and [puzzle] takes the first
 *   file that has it (the starter set first, then the packs in the order they were added). Packs
 *   are built so that this never happens (`build_pack.py` checks), but nothing breaks if it does.
 * - [PuzzleSource.randomIds] stays evenly random over all files: the sample is shared out between
 *   the files in proportion to how many puzzles each has in the range.
 * - [tags] adds up the counts of a tag over the files.
 *
 * Thread safety: queries take a read lock, and adding or removing a file takes the write lock, so a
 * file is never closed under a running query. Each call sees one set of files; a picker that makes
 * several calls may see a pack appear or disappear in between, which at worst gives it an id
 * [puzzle] no longer finds (the suppliers skip those).
 */
class CombinedPuzzleDatabase(private val random: Random = Random.Default) : PuzzleDatabase, Closeable {

    private val lock = ReentrantReadWriteLock()
    private var starter: SqlitePuzzleDatabase? = null
    private val packs = LinkedHashMap<String, SqlitePuzzleDatabase>()

    /** Sets the starter set (replacing and closing an earlier one). */
    fun setStarter(db: SqlitePuzzleDatabase) = lock.write {
        starter?.close()
        starter = db
    }

    /** Adds pack [id], or replaces (and closes) the file it had. */
    fun putPack(id: String, db: SqlitePuzzleDatabase) = lock.write {
        packs.put(id, db)?.close()
    }

    /** Removes and closes pack [id]; nothing if it isn't there. Afterward its file may be deleted. */
    fun removePack(id: String) = lock.write {
        packs.remove(id)?.close()
    }

    /** The ids of the packs in use. */
    val packIds: Set<String> get() = lock.read { packs.keys.toSet() }

    private fun <T> withFiles(block: (List<SqlitePuzzleDatabase>) -> T): T = lock.read {
        block(listOfNotNull(starter) + packs.values)
    }

    override fun ratingBounds(tag: String?): IntRange? = ratingBounds(tag, null)
    override fun randomIds(ratings: IntRange, tag: String?, limit: Int): List<String> = randomIds(ratings, tag, null, limit)
    override fun allIds(ratings: IntRange, tag: String?): List<String> = allIds(ratings, tag, null)

    override fun source(kind: TagKind): PuzzleSource = object : PuzzleSource {
        override fun ratingBounds(tag: String?) = this@CombinedPuzzleDatabase.ratingBounds(tag, kind)
        override fun randomIds(ratings: IntRange, tag: String?, limit: Int) =
            this@CombinedPuzzleDatabase.randomIds(ratings, tag, kind, limit)
        override fun allIds(ratings: IntRange, tag: String?) = this@CombinedPuzzleDatabase.allIds(ratings, tag, kind)
    }

    private fun ratingBounds(tag: String?, kind: TagKind?): IntRange? = withFiles { files ->
        val all = files.mapNotNull { it.ratingBounds(tag, kind) }
        if (all.isEmpty()) null else all.minOf { it.first }..all.maxOf { it.last }
    }

    private fun randomIds(ratings: IntRange, tag: String?, kind: TagKind?, limit: Int): List<String> = withFiles { files ->
        if (ratings.isEmpty() || limit <= 0 || files.isEmpty()) return@withFiles emptyList()
        if (files.size == 1) return@withFiles files[0].randomIds(ratings, tag, kind, limit)
        val counts = files.map { it.count(ratings, tag, kind) }
        val wanted = shareOut(counts, limit, random)
        files.indices.flatMap { i -> if (wanted[i] > 0) files[i].randomIds(ratings, tag, kind, wanted[i]) else emptyList() }
            .distinct()
            .shuffled(random)
    }

    private fun allIds(ratings: IntRange, tag: String?, kind: TagKind?): List<String> = withFiles { files ->
        if (files.size == 1) files[0].allIds(ratings, tag, kind) else files.flatMap { it.allIds(ratings, tag, kind) }.distinct()
    }

    override fun puzzle(id: String): Puzzle? = withFiles { files -> files.firstNotNullOfOrNull { it.puzzle(id) } }

    /** Whether any file has the puzzle [id]. */
    fun hasPuzzle(id: String): Boolean = puzzle(id) != null

    override fun tags(): List<TagRow> = withFiles { files -> mergeTags(files.map { it.tags() }) }

    override fun close() = lock.write {
        starter?.close()
        starter = null
        packs.values.forEach { it.close() }
        packs.clear()
    }

    companion object {
        /**
         * How many of [limit] random picks each file gets when file i holds `counts[i]` puzzles of
         * the range: each pick goes to a file with a chance in proportion to its count, and no file
         * is asked for more than it has.
         */
        internal fun shareOut(counts: List<Int>, limit: Int, random: Random): IntArray {
            val wanted = IntArray(counts.size)
            val left = counts.map { it.coerceAtLeast(0) }.toIntArray()
            var total = left.sum()
            repeat(limit) {
                if (total <= 0) return wanted
                var r = random.nextInt(total)
                var i = 0
                while (r >= left[i]) {
                    r -= left[i]
                    i++
                }
                wanted[i]++
                left[i]--
                total--
            }
            return wanted
        }

        /** The tags of several files as one list: a tag's counts are added up; the first family found is kept. */
        internal fun mergeTags(perFile: List<List<TagRow>>): List<TagRow> {
            if (perFile.size == 1) return perFile[0]
            val merged = LinkedHashMap<PracticeTag, TagRow>()
            for (rows in perFile) {
                for (row in rows) {
                    val earlier = merged[row.tag]
                    merged[row.tag] = if (earlier == null) {
                        row
                    } else {
                        earlier.copy(family = earlier.family ?: row.family, puzzleCount = earlier.puzzleCount + row.puzzleCount)
                    }
                }
            }
            return merged.values.toList()
        }
    }
}

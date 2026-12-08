package io.github.osu87.chesspuzzles.core.puzzle

import org.junit.jupiter.api.Assumptions.assumeTrue
import java.io.File
import java.util.TreeMap
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Runs [checkPuzzle] over every puzzle of the starter set. Skipped unless the environment variable
 * `PUZZLE_SWEEP_FILE` names an export of the set, because that file is large and not in git:
 *
 * ```
 * uv run --no-project python -I core/src/test/resources/puzzles/export_puzzles.py all app/src/main/assets/starter_puzzles.sqlite <somewhere>/starter_puzzles.tsv
 * PUZZLE_SWEEP_FILE=<somewhere>/starter_puzzles.tsv ./gradlew :core:test --tests "*StarterSetSweepTest" --rerun
 * ```
 *
 * It takes a minute or two, and writes what it found next to the export as
 * `<name>.report.txt`: the totals, every problem, the remarks by kind, how often each special move
 * occurs, and the puzzles whose last move has several mating moves. The test fails if any puzzle
 * has a problem.
 */
class StarterSetSweepTest {

    @Test
    fun `every puzzle of the starter set replays through the session`() {
        val file = System.getenv("PUZZLE_SWEEP_FILE")?.let(::File)?.takeIf { it.isFile }
        assumeTrue(file != null, "PUZZLE_SWEEP_FILE does not name a file: sweep skipped")
        checkNotNull(file)

        var puzzles = 0
        var moves = 0L
        val problems = ArrayList<String>()
        val remarks = TreeMap<String, MutableList<String>>()
        val specialMoves = TreeMap<String, MutableList<String>>()
        val byMatingLastMoves = TreeMap<Int, Int>()
        val severalMates = ArrayList<String>()

        PuzzleTsv.forEach(file) { puzzle ->
            val findings = checkPuzzle(puzzle)
            puzzles++
            moves += puzzle.moves.size
            findings.problems.mapTo(problems) { "${puzzle.id}: $it" }
            for ((kind, detail) in findings.remarks) remarks.getOrPut(kind) { ArrayList() } += detail
            for (special in findings.specialMoves) specialMoves.getOrPut(special) { ArrayList() } += puzzle.id
            byMatingLastMoves.merge(findings.matingLastMoves, 1, Int::plus)
            if (findings.matingLastMoves >= 2) severalMates += "${puzzle.id} ${findings.matingLastMoves}"
        }

        File(file.path + ".report.txt").printWriter(Charsets.UTF_8).use { out ->
            out.println("Puzzles: $puzzles, moves: $moves")
            out.println("Problems: ${problems.size}")
            problems.forEach { out.println("  $it") }
            out.println("Remarks:")
            for ((kind, details) in remarks) {
                out.println("  $kind: ${details.size}")
                details.take(40).forEach { out.println("    $it") }
            }
            out.println("Special moves (how many puzzles have each, and the first few):")
            for ((special, ids) in specialMoves) out.println("  $special: ${ids.size} (${ids.take(5).joinToString(" ")})")
            out.println("Puzzles by number of mating moves in the last position:")
            for ((mates, count) in byMatingLastMoves) out.println("  $mates: $count")
            out.println("Puzzles with several mating last moves (id, how many): ${severalMates.size}")
            severalMates.forEach { out.println("  $it") }
        }

        assertEquals(emptyList(), problems.take(50), "${problems.size} problems in $puzzles puzzles; see the report")
    }
}

package io.github.osu87.chesspuzzles.core.puzzle

import io.github.osu87.chesspuzzles.core.model.Puzzle
import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Replays real puzzles from the starter set, kept in `puzzles/fixture.tsv`. The file is written by
 * `puzzles/export_puzzles.py`, which explains how the puzzles are picked; the tests below also check
 * that the pick still covers what it is meant to cover. [StarterSetSweepTest] does the same replay
 * for the whole starter set when asked to.
 */
class PuzzleFixtureTest {

    @Test
    fun `the fixture is a few hundred different puzzles in a small file`() {
        assertTrue(puzzles.size in 200..500, "${puzzles.size} puzzles")
        assertEquals(puzzles.size, puzzles.map { it.id }.toSet().size)

        val bytes = assertNotNull(javaClass.getResourceAsStream(FIXTURE)).use { it.readBytes().size }
        assertTrue(bytes < 200_000, "$bytes bytes")
    }

    @Test
    fun `every puzzle replays through the session - legal moves, solved, a win`() {
        val problems = findings.flatMap { (puzzle, found) -> found.problems.map { "${puzzle.id}: $it" } }

        assertEquals(emptyList(), problems)
    }

    @Test
    fun `every puzzle tagged mate ends in checkmate`() {
        val mates = puzzles.filter { "mate" in it.themes }
        assertTrue(mates.size >= 60, "${mates.size} mate puzzles")

        for (puzzle in mates) {
            val session = PuzzleSession(puzzle)
            for (index in puzzle.moves.indices) {
                if (index % 2 == 0) session.playOpponentMove() else session.tryMove(session.solution.moves[index])
            }
            assertTrue(session.state.isFinished, puzzle.id)
            assertTrue(session.state.position.isCheckmate, puzzle.id)
            assertEquals(PuzzleResult.WIN, session.state.result, puzzle.id)
        }
    }

    @Test
    fun `every mating move in the last position is accepted, whichever one is stored`() {
        val withSeveral = puzzles.filter { findings.getValue(it).matingLastMoves >= 2 }
        assertTrue(withSeveral.size >= 10, "${withSeveral.size} puzzles with more than one mating last move")
        // The record in the starter set: seven different mates.
        assertEquals(7, findings.getValue(puzzles.single { it.id == "HRfnO" }).matingLastMoves)

        for (puzzle in withSeveral) {
            val line = SolutionLine.of(puzzle)
            val beforeLast = line.positions[line.moves.lastIndex]
            val mates = beforeLast.legalMoves.filter { beforeLast.play(it).isCheckmate }
            assertTrue(line.moves.last() in mates, puzzle.id)

            for (mate in mates) {
                val session = PuzzleSession(puzzle)
                for (index in 0 until line.moves.lastIndex) {
                    if (index % 2 == 0) session.playOpponentMove() else session.tryMove(line.moves[index])
                }
                assertEquals(MoveOutcome.SOLVED, session.tryMove(mate), "${puzzle.id} $mate")
                assertEquals(PuzzleResult.WIN, session.state.result, "${puzzle.id} $mate")
                assertTrue(session.state.position.isCheckmate, "${puzzle.id} $mate")
                assertEquals(mate, session.state.lastMove, "${puzzle.id} $mate")
            }
        }
    }

    @Test
    fun `the notation of every move is the same as chesslib's`() {
        val different = findings.values.flatMap { it.remarks }.filter { it.first.startsWith("notation") }

        assertEquals(emptyList(), different)
        assertTrue(puzzles.sumOf { it.moves.size } > 1_500)
    }

    @Test
    fun `where Lichess tags a puzzle with a fact about its moves, this code finds the same`() {
        // "Not borne out" means the tag is there and the code disagrees. (A tag that is missing is
        // normal: some puzzles carry hardly any.) The one exception is tagged `promotion` for a
        // pawn that only threatens to promote.
        val disagreements = findings.values.flatMap { it.remarks }.filter { it.first.endsWith("not borne out") }

        assertEquals(listOf("theme promotion: not borne out" to "qsYK7"), disagreements)
    }

    @Test
    fun `the fixture has every mate theme, and nearly every theme there is`() {
        val themes = puzzles.flatMap { it.themes }.toSet()
        val mateThemes = setOf(
            "mate", "mateIn1", "mateIn2", "mateIn3", "mateIn4", "mateIn5",
            "anastasiaMate", "arabianMate", "backRankMate", "balestraMate", "blindSwineMate", "bodenMate",
            "cornerMate", "doubleBishopMate", "dovetailMate", "epauletteMate", "hookMate", "killBoxMate",
            "morphysMate", "operaMate", "pillsburysMate", "smotheredMate", "swallowstailMate", "triangleMate",
            "vukovicMate",
        )

        assertEquals(emptySet(), mateThemes - themes)
        assertTrue(themes.size >= 73, "${themes.size} themes")
    }

    @Test
    fun `the fixture has every solution length in the starter set, and the whole rating range`() {
        val lengths = puzzles.map { it.moves.size }.toSet()

        assertEquals((2..26 step 2).toSet() + 34, lengths)
        assertTrue(puzzles.minOf { it.rating } < 500)
        assertTrue(puzzles.maxOf { it.rating } > 2800)
    }

    @Test
    fun `the fixture has en passant, every castling and every promotion, by both sides and as mates`() {
        val present = findings.values.flatMap { it.specialMoves }.toSet()
        val wanted = buildSet {
            for (who in listOf("solver", "opponent")) {
                add("$who:enPassant")
                for (color in listOf("white", "black")) {
                    add("$who:castle-$color-kingside")
                    add("$who:castle-$color-queenside")
                }
                for (piece in "qrbn") add("$who:promotion-$piece")
                add("$who:promotion-capture")
            }
            add("mate-by:enPassant")
            add("mate-by:castle-white-kingside")
            for (piece in "qrbn") add("mate-by:promotion-$piece")
            add("mate-by:promotion-capture")
            add("start:enPassant")
        }

        assertEquals(emptySet(), wanted - present)
    }

    private companion object {
        const val FIXTURE = "/puzzles/fixture.tsv"

        val puzzles: List<Puzzle> by lazy { PuzzleTsv.readResource(FIXTURE) }

        /** [checkPuzzle] for every puzzle, worked out once for all the tests. */
        val findings: Map<Puzzle, PuzzleFindings> by lazy { puzzles.associateWith(::checkPuzzle) }
    }
}

package io.github.osu87.chesspuzzles.core.puzzle

import com.github.bhlangonijr.chesslib.Side
import com.github.bhlangonijr.chesslib.move.MoveList
import io.github.osu87.chesspuzzles.core.chess.Move
import io.github.osu87.chesspuzzles.core.chess.PieceType
import io.github.osu87.chesspuzzles.core.chess.Position
import io.github.osu87.chesspuzzles.core.model.Puzzle
import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import com.github.bhlangonijr.chesslib.move.Move as LibMove

/**
 * What [checkPuzzle] found in one puzzle.
 *
 * @property problems Things that must not happen: the puzzle cannot be replayed as stored, or the
 *   chess code contradicts itself. Empty for a good puzzle.
 * @property remarks Things worth counting but not failures, as kind to detail: where this code's
 *   notation differs from chesslib's, and where a Lichess theme tag does not match the moves.
 * @property specialMoves The special moves in the line and who makes them, such as
 *   `solver:enPassant`, `opponent:castle-black-queenside`, `solver:promotion-n`,
 *   `opponent:promotion-capture`, and `mate-by:enPassant` when the last move is one.
 * @property matingLastMoves How many of the legal moves in the last position the solver sees give
 *   checkmate.
 */
internal class PuzzleFindings(
    val problems: List<String>,
    val remarks: List<Pair<String, String>>,
    val specialMoves: Set<String>,
    val matingLastMoves: Int,
)

/**
 * Replays [puzzle] through [PuzzleSession] the way a player would and checks everything that can be
 * checked without a second chess program:
 *
 * - the stored FEN is one [Position] reads and writes back unchanged;
 * - every stored move is legal, and playing them solves the puzzle with a win in one try;
 * - a puzzle tagged `mate` ends in checkmate;
 * - every position along the line survives a trip through its own FEN;
 * - every mating move in the last position is accepted, not just the stored one;
 * - hints point at the stored moves and give a draw; "show solution" replays the line as a loss.
 */
internal fun checkPuzzle(puzzle: Puzzle): PuzzleFindings {
    val problems = ArrayList<String>()
    val remarks = ArrayList<Pair<String, String>>()
    val specialMoves = sortedSetOf<String>()

    fun done(matingLastMoves: Int = 0) = PuzzleFindings(problems, remarks, specialMoves, matingLastMoves)

    val start = Position.fromFenOrNull(puzzle.fen)
    if (start == null) {
        problems += "the FEN is refused: ${puzzle.fen}"
        return done()
    }
    if (start.fen != puzzle.fen) problems += "the FEN ${puzzle.fen} is written back as ${start.fen}"

    val line = try {
        SolutionLine.of(puzzle)
    } catch (e: IllegalArgumentException) {
        problems += "the stored line cannot be played: ${e.message}"
        return done()
    }
    val end = line.positions.last()

    // Solve it as a player who knows the answer.
    val session = PuzzleSession(puzzle)
    if (session.solverColor != start.sideToMove.opposite) problems += "wrong solver colour"
    for (index in line.moves.indices) {
        val stored = line.moves[index]
        if (index % 2 == 0) {
            if (session.playOpponentMove() != stored) problems += "move $index: the opponent's move was not played"
        } else {
            val expected = if (index == line.moves.lastIndex) MoveOutcome.SOLVED else MoveOutcome.CORRECT
            val outcome = session.tryMove(stored)
            if (outcome != expected) problems += "move $index: $stored gave $outcome, expected $expected"
        }
        if (session.state.position != line.positions[index + 1]) problems += "move $index: wrong position afterwards"
        if (session.state.lastMove != stored) problems += "move $index: wrong last move"
    }
    val solved = session.state
    if (!solved.isFinished) problems += "not finished after the last move"
    if (solved.result != PuzzleResult.WIN) problems += "result ${solved.result} instead of a win"
    if (solved.tries != 1 || solved.hintUsed || solved.solutionShown) problems += "tries or flags changed on a clean solve"

    if ("mate" in puzzle.themes && !end.isCheckmate) problems += "tagged mate but the last position is not checkmate"

    // A position's own FEN must lead back to it.
    for ((index, position) in line.positions.withIndex()) {
        val again = Position.fromFenOrNull(position.fen)
        if (again != position || again.legalMoves.toSet() != position.legalMoves.toSet()) {
            problems += "position $index does not survive its FEN ${position.fen}"
        }
    }

    // Every mate in the last position has to be accepted.
    val lastIndex = line.moves.lastIndex
    val beforeLast = line.positions[lastIndex]
    val mates = beforeLast.legalMoves.filter { beforeLast.play(it).isCheckmate }
    if (end.isCheckmate && line.moves[lastIndex] !in mates) problems += "the stored mate is not among the mating moves"
    for (mate in mates) {
        if (mate == line.moves[lastIndex]) continue
        val other = PuzzleSession(puzzle)
        for (index in 0 until lastIndex) {
            if (index % 2 == 0) other.playOpponentMove() else other.tryMove(line.moves[index])
        }
        if (other.tryMove(mate) != MoveOutcome.SOLVED || other.state.result != PuzzleResult.WIN) {
            problems += "the other mate $mate is not accepted"
        }
    }

    // With a hint on every move: a draw, and each hint is the stored move's piece.
    val hinted = PuzzleSession(puzzle)
    for (index in line.moves.indices) {
        if (index % 2 == 0) {
            hinted.playOpponentMove()
        } else {
            if (hinted.hint() != line.moves[index].from) problems += "move $index: wrong hint"
            hinted.tryMove(line.moves[index])
        }
    }
    if (hinted.state.result != PuzzleResult.DRAW || !hinted.state.isFinished) problems += "a hinted solve is not a draw"

    // Giving up at the start: a loss, and the whole line is replayed.
    val shown = PuzzleSession(puzzle)
    shown.showSolution()
    val replayed = generateSequence { shown.playSolutionMove() }.toList()
    if (replayed != line.moves || shown.state.position != end || shown.state.result != PuzzleResult.LOSS) {
        problems += "show solution does not replay the line as a loss"
    }

    collectSpecialMoves(line, specialMoves)
    if (puzzle.fen.split(' ')[3] != "-") specialMoves += "start:enPassant"
    compareWithChesslibNotation(puzzle, line, remarks)
    compareWithThemes(puzzle, line, specialMoves, remarks)
    return done(mates.size)
}

private fun collectSpecialMoves(line: SolutionLine, into: MutableSet<String>) {
    for ((index, move) in line.moves.withIndex()) {
        val before = line.positions[index]
        val kinds = ArrayList<String>()
        if (before.isEnPassant(move)) kinds += "enPassant"
        if (before.isCastling(move)) {
            val color = before.sideToMove.name.lowercase()
            val side = if (move.to.file > move.from.file) "kingside" else "queenside"
            kinds += "castle-$color-$side"
        }
        move.promotion?.let {
            kinds += "promotion-${it.letter}"
            if (before.isCapture(move)) kinds += "promotion-capture"
        }
        val who = if (index % 2 == 0) "opponent" else "solver"
        for (kind in kinds) {
            into += "$who:$kind"
            if (index == line.moves.lastIndex && line.positions.last().isCheckmate) into += "mate-by:$kind"
        }
    }
}

/** The line's notation according to chesslib, or null when chesslib cannot write it. */
internal fun chesslibNotation(fen: String, ucis: List<String>): List<String>? =
    try {
        val moveList = MoveList(fen)
        var side = if (fen.split(' ')[1] == "w") Side.WHITE else Side.BLACK
        for (uci in ucis) {
            moveList.add(LibMove(uci, side))
            side = side.flip()
        }
        moveList.toSanArray().toList()
    } catch (e: RuntimeException) {
        null
    }

private fun compareWithChesslibNotation(puzzle: Puzzle, line: SolutionLine, remarks: MutableList<Pair<String, String>>) {
    val theirs = chesslibNotation(puzzle.fen, puzzle.moves)
    if (theirs == null) {
        remarks += "notation: chesslib fails" to puzzle.id
    } else if (theirs != line.sans) {
        val index = line.sans.indices.first { line.sans[it] != theirs.getOrNull(it) }
        remarks += "notation: differs from chesslib" to
            "${puzzle.id} move $index in ${line.positions[index].fen}: ${line.sans[index]} here, ${theirs.getOrNull(index)} there"
    }
}

/**
 * Lichess tags its puzzles with the same facts this code works out for itself, so the two can be
 * compared. A mismatch is only a remark: tags are also voted on by players.
 */
private fun compareWithThemes(
    puzzle: Puzzle,
    line: SolutionLine,
    specialMoves: Set<String>,
    remarks: MutableList<Pair<String, String>>,
) {
    val themes = puzzle.themes
    val solverMoves = line.moves.filterIndexed { index, _ -> index % 2 == 1 }
    val isMate = line.positions.last().isCheckmate

    fun compare(theme: String, holds: Boolean) {
        if ((theme in themes) != holds) {
            remarks += "theme $theme: ${if (holds) "missing" else "not borne out"}" to puzzle.id
        }
    }

    compare("mate", isMate)
    for (n in 1..4) compare("mateIn$n", isMate && solverMoves.size == n)
    compare("mateIn5", isMate && solverMoves.size >= 5)
    compare("oneMove", solverMoves.size == 1)
    compare("short", solverMoves.size == 2)
    compare("long", solverMoves.size == 3)
    compare("veryLong", solverMoves.size >= 4)
    compare("enPassant", "solver:enPassant" in specialMoves)
    compare("castling", specialMoves.any { it.startsWith("solver:castle-") })
    compare("promotion", solverMoves.any { it.promotion != null })
    // Lichess: a promotion to less than a queen, except that a mating promotion only counts when
    // it is to a knight (a rook or bishop that mates is no better than a queen).
    fun Move.isLesserPromotion() = promotion != null && promotion != PieceType.QUEEN
    val lastIsUnderPromotion =
        if (isMate) solverMoves.last().promotion == PieceType.KNIGHT else solverMoves.last().isLesserPromotion()
    compare("underPromotion", lastIsUnderPromotion || solverMoves.dropLast(1).any { it.isLesserPromotion() })
}

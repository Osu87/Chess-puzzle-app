package io.github.osu87.chesspuzzles.core.puzzle

import io.github.osu87.chesspuzzles.core.chess.Color
import io.github.osu87.chesspuzzles.core.chess.Move
import io.github.osu87.chesspuzzles.core.chess.Piece
import io.github.osu87.chesspuzzles.core.chess.PieceType
import io.github.osu87.chesspuzzles.core.chess.Position
import io.github.osu87.chesspuzzles.core.chess.Square
import io.github.osu87.chesspuzzles.core.chess.move
import io.github.osu87.chesspuzzles.core.model.Puzzle
import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** A session whose opponent has made the first move, so that the player is to move. */
private fun started(puzzle: Puzzle): PuzzleSession = PuzzleSession(puzzle).also { it.playOpponentMove() }

/** Plays the stored moves up to, not including, the move with this index in the puzzle. */
private fun PuzzleSession.playUpTo(index: Int) {
    while (state.movesPlayed < index) {
        when (state.phase) {
            PuzzlePhase.OPPONENT_TO_MOVE -> playOpponentMove()
            PuzzlePhase.PLAYER_TO_MOVE -> tryMove(solution.moves[state.movesPlayed])
            else -> error("Cannot play on in ${state.phase}")
        }
    }
}

/** Takes the session to the end the quickest way its phase allows. */
private fun PuzzleSession.finish() {
    while (!state.isFinished) {
        when (state.phase) {
            PuzzlePhase.OPPONENT_TO_MOVE -> playOpponentMove()
            PuzzlePhase.PLAYER_TO_MOVE -> tryMove(solution.moves[state.movesPlayed])
            PuzzlePhase.WRONG_MOVE_SHOWN -> takeBackWrongMove()
            PuzzlePhase.SHOWING_SOLUTION -> playSolutionMove()
            PuzzlePhase.FINISHED -> Unit
        }
    }
}

class PuzzleSessionTest {

    // ---- Start and the opponent's first move ----

    @Test
    fun `a new session shows the stored position and waits for the opponent's first move`() {
        val session = PuzzleSession(TestPuzzles.MATE_IN_TWO)
        val state = session.state

        assertSame(TestPuzzles.MATE_IN_TWO, session.puzzle)
        assertEquals(PuzzlePhase.OPPONENT_TO_MOVE, state.phase)
        assertEquals(TestPuzzles.MATE_IN_TWO.fen, state.position.fen)
        assertNull(state.lastMove)
        assertNull(state.hintSquare)
        assertEquals(0, state.movesPlayed)
        assertEquals(0, state.wrongMoves)
        assertEquals(1, state.tries)
        assertFalse(state.hintUsed)
        assertFalse(state.solutionShown)
        assertNull(state.result)
        assertFalse(state.isFinished)
    }

    @Test
    fun `the solver has the side that does not move first`() {
        // Black moves first in this FEN, White in that one.
        assertEquals(Color.WHITE, PuzzleSession(TestPuzzles.MATE_IN_TWO).solverColor)
        assertEquals(Color.BLACK, PuzzleSession(TestPuzzles.LONG).solverColor)
    }

    @Test
    fun `the opponent's first move is a step of its own and is the last move to highlight`() {
        val session = PuzzleSession(TestPuzzles.MATE_IN_TWO)
        val stored = session.state.position

        val played = session.playOpponentMove()

        assertEquals(move("h6g5"), played)
        val state = session.state
        assertEquals(PuzzlePhase.PLAYER_TO_MOVE, state.phase)
        assertEquals(move("h6g5"), state.lastMove)
        assertEquals(stored.play(move("h6g5")), state.position)
        assertEquals(session.solverColor, state.position.sideToMove)
        assertEquals(1, state.movesPlayed)
        assertNull(state.result)
    }

    @Test
    fun `the player cannot move before the opponent's first move is on the board`() {
        val session = PuzzleSession(TestPuzzles.MATE_IN_TWO)
        val before = session.state

        // Kg5 is the opponent's own move, and legal in the position shown.
        assertEquals(MoveOutcome.REFUSED, session.tryMove(move("h6g5")))
        assertEquals(MoveOutcome.REFUSED, session.tryMove(move("h1h5")))
        assertEquals(before, session.state)
    }

    // ---- Moves that are not legal ----

    @Test
    fun `a move that is not legal is refused, changes nothing and is not a try`() {
        val session = started(TestPuzzles.MATE_IN_TWO)
        val before = session.state
        val notLegal = listOf(
            "g3g2", // into the rook's line
            "e4e5", // onto a blocked square
            "h1a8", // not how a rook moves
            "g5g6", // the opponent's king
            "a1a2", // from an empty square
            "h1h1", // nowhere
            "b3b4q", // a promotion that is none
        )
        for (uci in notLegal) {
            assertEquals(MoveOutcome.REFUSED, session.tryMove(move(uci)), uci)
            assertEquals(before, session.state, uci)
        }
        assertEquals(1, session.state.tries)
        assertNull(session.state.result)

        session.finish()
        assertEquals(PuzzleResult.WIN, session.state.result)
        assertEquals(1, session.state.tries)
    }

    // ---- The right moves ----

    @Test
    fun `the stored move is accepted and the opponent's reply is a separate step`() {
        val session = started(TestPuzzles.MATE_IN_TWO)
        val before = session.state.position

        assertEquals(MoveOutcome.CORRECT, session.tryMove(move("h1h5")))
        var state = session.state
        assertEquals(PuzzlePhase.OPPONENT_TO_MOVE, state.phase)
        assertEquals(before.play(move("h1h5")), state.position)
        assertEquals(move("h1h5"), state.lastMove)
        assertEquals(2, state.movesPlayed)
        assertNull(state.result)

        assertEquals(move("g6h5"), session.playOpponentMove())
        state = session.state
        assertEquals(PuzzlePhase.PLAYER_TO_MOVE, state.phase)
        assertEquals(before.play(move("h1h5")).play(move("g6h5")), state.position)
        assertEquals(move("g6h5"), state.lastMove)
        assertEquals(3, state.movesPlayed)
    }

    @Test
    fun `the last stored move solves the puzzle with a win`() {
        val session = started(TestPuzzles.MATE_IN_TWO)
        session.tryMove(move("h1h5"))
        session.playOpponentMove()

        assertEquals(MoveOutcome.SOLVED, session.tryMove(move("b7g7")))

        val state = session.state
        assertEquals(PuzzlePhase.FINISHED, state.phase)
        assertTrue(state.isFinished)
        assertEquals(PuzzleResult.WIN, state.result)
        assertEquals(1, state.tries)
        assertEquals(move("b7g7"), state.lastMove)
        assertEquals(4, state.movesPlayed)
        assertTrue(state.position.isCheckmate)
        assertEquals(session.solution.positions.last(), state.position)
        assertFalse(state.hintUsed)
        assertFalse(state.solutionShown)
    }

    @Test
    fun `a puzzle of one move`() {
        val session = PuzzleSession(TestPuzzles.ONE_MOVE)

        assertEquals(move("h4g3"), session.playOpponentMove())
        assertEquals(MoveOutcome.SOLVED, session.tryMove(move("a7a8")))

        assertTrue(session.state.isFinished)
        assertEquals(PuzzleResult.WIN, session.state.result)
        assertEquals(1, session.state.tries)
        assertEquals(2, session.state.movesPlayed)
        assertTrue(session.state.position.isCheckmate)
    }

    @Test
    fun `a puzzle that does not end in mate is solved by its last stored move`() {
        val session = started(TestPuzzles.THREE_MOVES)

        assertEquals(MoveOutcome.CORRECT, session.tryMove(move("d1d8")))
        assertEquals(move("e8d8"), session.playOpponentMove())
        assertEquals(MoveOutcome.CORRECT, session.tryMove(move("b7b8")))
        assertEquals(move("d8d7"), session.playOpponentMove())
        assertEquals(MoveOutcome.SOLVED, session.tryMove(move("b8f8")))

        assertTrue(session.state.isFinished)
        assertFalse(session.state.position.isCheckmate)
        assertEquals(PuzzleResult.WIN, session.state.result)
        assertEquals(6, session.state.movesPlayed)
    }

    @Test
    fun `a long puzzle is solved one move at a time`() {
        val session = PuzzleSession(TestPuzzles.LONG)
        val stored = TestPuzzles.LONG.moves.map(Move::fromUci)
        assertEquals(34, stored.size)

        for (index in stored.indices step 2) {
            assertEquals(PuzzlePhase.OPPONENT_TO_MOVE, session.state.phase)
            assertEquals(stored[index], session.playOpponentMove())
            assertEquals(PuzzlePhase.PLAYER_TO_MOVE, session.state.phase)
            assertEquals(Color.BLACK, session.state.position.sideToMove)

            val expected = if (index + 1 == stored.lastIndex) MoveOutcome.SOLVED else MoveOutcome.CORRECT
            assertEquals(expected, session.tryMove(stored[index + 1]), "move ${index + 1}")
            assertEquals(stored[index + 1], session.state.lastMove)
            assertEquals(index + 2, session.state.movesPlayed)
        }

        assertTrue(session.state.isFinished)
        assertEquals(PuzzleResult.WIN, session.state.result)
        assertEquals(1, session.state.tries)
        assertEquals(session.solution.positions.last(), session.state.position)
    }

    // ---- Wrong moves ----

    @Test
    fun `a wrong move is shown on the board, is a loss at once, and is then taken back`() {
        val session = started(TestPuzzles.MATE_IN_TWO)
        val before = session.state

        assertEquals(MoveOutcome.WRONG, session.tryMove(move("b3b4")))

        var state = session.state
        assertEquals(PuzzlePhase.WRONG_MOVE_SHOWN, state.phase)
        assertEquals(before.position.play(move("b3b4")), state.position)
        assertEquals(move("b3b4"), state.lastMove)
        assertEquals(1, state.wrongMoves)
        assertEquals(2, state.tries)
        assertEquals(PuzzleResult.LOSS, state.result)
        assertEquals(1, state.movesPlayed)
        assertFalse(state.isFinished)

        assertTrue(session.takeBackWrongMove())

        state = session.state
        assertEquals(PuzzlePhase.PLAYER_TO_MOVE, state.phase)
        assertEquals(before.position, state.position)
        assertEquals(move("h6g5"), state.lastMove)
        assertEquals(2, state.tries)
        assertEquals(PuzzleResult.LOSS, state.result)
    }

    @Test
    fun `while a wrong move is on the board only taking it back or the solution is possible`() {
        val session = started(TestPuzzles.MATE_IN_TWO)
        session.tryMove(move("b3b4"))
        val shown = session.state

        assertEquals(MoveOutcome.REFUSED, session.tryMove(move("h1h5")))
        assertEquals(MoveOutcome.REFUSED, session.tryMove(move("c5b4"))) // legal for the opponent here
        assertNull(session.playOpponentMove())
        assertNull(session.hint())
        assertNull(session.playSolutionMove())
        assertEquals(shown, session.state)
    }

    @Test
    fun `after a loss the player carries on to the end and only the tries change`() {
        val session = started(TestPuzzles.MATE_IN_TWO)

        assertEquals(MoveOutcome.WRONG, session.tryMove(move("b3b4")))
        session.takeBackWrongMove()
        assertEquals(MoveOutcome.WRONG, session.tryMove(move("b7h7")))
        session.takeBackWrongMove()
        assertEquals(MoveOutcome.CORRECT, session.tryMove(move("h1h5")))
        assertEquals(PuzzleResult.LOSS, session.state.result)
        session.playOpponentMove()
        assertEquals(MoveOutcome.WRONG, session.tryMove(move("g4h5")))
        assertEquals(3, session.state.movesPlayed)
        session.takeBackWrongMove()
        assertEquals(MoveOutcome.SOLVED, session.tryMove(move("b7g7")))

        val state = session.state
        assertTrue(state.isFinished)
        assertEquals(PuzzleResult.LOSS, state.result)
        assertEquals(3, state.wrongMoves)
        assertEquals(4, state.tries)
        assertTrue(state.position.isCheckmate)
    }

    @Test
    fun `a wrong move after a correct first move is still a loss`() {
        val session = started(TestPuzzles.MATE_IN_TWO)
        session.tryMove(move("h1h5"))
        session.playOpponentMove()
        assertNull(session.state.result)

        assertEquals(MoveOutcome.WRONG, session.tryMove(move("g4h5")))

        assertEquals(PuzzleResult.LOSS, session.state.result)
        session.finish()
        assertEquals(PuzzleResult.LOSS, session.state.result)
        assertEquals(2, session.state.tries)
    }

    // ---- Promotion, en passant, castling ----

    @Test
    fun `promoting to the wrong piece is a wrong move`() {
        val session = PuzzleSession(TestPuzzles.PROMOTION)
        session.playUpTo(5)
        assertTrue(session.state.position.isPromotion(Square.D7, Square.D8))

        assertEquals(MoveOutcome.WRONG, session.tryMove(Move(Square.D7, Square.D8, PieceType.ROOK)))
        assertEquals(Piece(Color.WHITE, PieceType.ROOK), session.state.position.pieceAt(Square.D8))
        assertEquals(PuzzleResult.LOSS, session.state.result)
        session.takeBackWrongMove()
        assertEquals(Piece(Color.WHITE, PieceType.PAWN), session.state.position.pieceAt(Square.D7))

        assertEquals(MoveOutcome.SOLVED, session.tryMove(Move(Square.D7, Square.D8, PieceType.QUEEN)))
        assertEquals(Piece(Color.WHITE, PieceType.QUEEN), session.state.position.pieceAt(Square.D8))
        assertEquals(2, session.state.tries)
    }

    @Test
    fun `a promotion without its piece is refused, not wrong`() {
        val session = PuzzleSession(TestPuzzles.PROMOTION)
        session.playUpTo(5)
        val before = session.state

        assertEquals(MoveOutcome.REFUSED, session.tryMove(Move(Square.D7, Square.D8)))

        assertEquals(before, session.state)
        assertNull(session.state.result)
    }

    @Test
    fun `an under-promotion has to be to the stored piece`() {
        val session = started(TestPuzzles.UNDER_PROMOTION)

        assertEquals(MoveOutcome.WRONG, session.tryMove(move("e7e8q")))
        session.takeBackWrongMove()
        assertEquals(MoveOutcome.CORRECT, session.tryMove(move("e7e8n")))

        assertEquals(Piece(Color.WHITE, PieceType.KNIGHT), session.state.position.pieceAt(Square.E8))
        assertTrue(session.state.position.isCheck)
        session.finish()
        assertEquals(PuzzleResult.LOSS, session.state.result)
        assertEquals(2, session.state.tries)
    }

    @Test
    fun `an en passant capture as the solution`() {
        val session = PuzzleSession(TestPuzzles.EN_PASSANT)
        session.playUpTo(3)
        assertEquals(move("f7f5"), session.state.lastMove)
        assertTrue(session.state.position.isEnPassant(move("e5f6")))

        assertEquals(MoveOutcome.SOLVED, session.tryMove(move("e5f6")))

        assertEquals(Piece(Color.WHITE, PieceType.PAWN), session.state.position.pieceAt(Square.F6))
        assertNull(session.state.position.pieceAt(Square.F5))
        assertEquals(PuzzleResult.WIN, session.state.result)
    }

    @Test
    fun `castling as the solution`() {
        val session = started(TestPuzzles.CASTLING)
        assertTrue(Square.C1 in session.state.position.legalDestinations(Square.E1))

        assertEquals(MoveOutcome.CORRECT, session.tryMove(move("e1c1")))

        assertEquals(Piece(Color.WHITE, PieceType.KING), session.state.position.pieceAt(Square.C1))
        assertEquals(Piece(Color.WHITE, PieceType.ROOK), session.state.position.pieceAt(Square.D1))
        assertTrue(session.state.position.isCheck)
        session.finish()
        assertEquals(PuzzleResult.WIN, session.state.result)
    }

    // ---- Any checkmate is right ----

    @Test
    fun `either of two mating moves on the last move is accepted`() {
        for (mate in listOf("h1h8", "c2c8")) {
            val session = started(TestPuzzles.TWO_MATES)

            assertEquals(MoveOutcome.SOLVED, session.tryMove(move(mate)), mate)

            val state = session.state
            assertTrue(state.isFinished, mate)
            assertTrue(state.position.isCheckmate, mate)
            assertEquals(move(mate), state.lastMove, mate)
            assertEquals(PuzzleResult.WIN, state.result, mate)
            assertEquals(1, state.tries, mate)
            assertEquals(2, state.movesPlayed, mate)
        }
    }

    @Test
    fun `a check that is not mate is still a wrong move`() {
        val session = started(TestPuzzles.TWO_MATES)

        assertEquals(MoveOutcome.WRONG, session.tryMove(move("c2a4")))

        assertTrue(session.state.position.isCheck)
        assertFalse(session.state.position.isCheckmate)
        assertEquals(PuzzleResult.LOSS, session.state.result)
    }

    @Test
    fun `a mate after a wrong move finishes the puzzle but stays a loss`() {
        val session = started(TestPuzzles.TWO_MATES)
        session.tryMove(move("c2a4"))
        session.takeBackWrongMove()

        assertEquals(MoveOutcome.SOLVED, session.tryMove(move("c2c8")))

        assertEquals(PuzzleResult.LOSS, session.state.result)
        assertEquals(2, session.state.tries)
    }

    @Test
    fun `a mate that comes sooner than the stored line ends the puzzle at once`() {
        for (mate in listOf("h1h8", "c2c8")) {
            val session = started(TestPuzzles.SLOW_MATE)

            assertEquals(MoveOutcome.SOLVED, session.tryMove(move(mate)), mate)

            assertTrue(session.state.isFinished, mate)
            assertTrue(session.state.position.isCheckmate, mate)
            assertEquals(PuzzleResult.WIN, session.state.result, mate)
            assertEquals(2, session.state.movesPlayed, mate)
            assertNull(session.playOpponentMove(), mate)
        }
    }

    @Test
    fun `the stored line of that puzzle works too`() {
        val session = started(TestPuzzles.SLOW_MATE)

        assertEquals(MoveOutcome.CORRECT, session.tryMove(move("h1h2")))
        assertEquals(move("a8b8"), session.playOpponentMove())
        assertEquals(MoveOutcome.SOLVED, session.tryMove(move("h2h8")))
        assertEquals(PuzzleResult.WIN, session.state.result)
    }

    // ---- Hint ----

    @Test
    fun `a hint gives the square of the piece to move and turns a win into a draw`() {
        val session = started(TestPuzzles.MATE_IN_TWO)

        assertEquals(Square.H1, session.hint())

        assertEquals(Square.H1, session.state.hintSquare)
        assertTrue(session.state.hintUsed)
        assertNull(session.state.result) // not decided yet: a wrong move would still make it a loss
        assertEquals(PuzzlePhase.PLAYER_TO_MOVE, session.state.phase)
        assertEquals(1, session.state.tries)

        assertEquals(MoveOutcome.CORRECT, session.tryMove(move("h1h5")))
        assertNull(session.state.hintSquare)
        assertNull(session.state.result)
        session.playOpponentMove()
        assertNull(session.state.hintSquare)
        assertEquals(MoveOutcome.SOLVED, session.tryMove(move("b7g7")))

        assertEquals(PuzzleResult.DRAW, session.state.result)
        assertTrue(session.state.hintUsed)
        assertEquals(1, session.state.tries)
    }

    @Test
    fun `a hint for a later move is the square of that move's piece`() {
        val session = started(TestPuzzles.THREE_MOVES)
        session.playUpTo(3)
        assertEquals(Square.B7, session.hint())
        session.playUpTo(5)
        assertNull(session.state.hintSquare)
        assertEquals(Square.B8, session.hint())

        session.finish()
        assertEquals(PuzzleResult.DRAW, session.state.result)
    }

    @Test
    fun `the hint goes away while a wrong move is shown and comes back when it is taken back`() {
        val session = started(TestPuzzles.MATE_IN_TWO)
        session.hint()

        session.tryMove(move("b3b4"))
        assertNull(session.state.hintSquare)
        session.takeBackWrongMove()
        assertEquals(Square.H1, session.state.hintSquare)

        session.tryMove(move("h1h5"))
        session.playOpponentMove()
        session.tryMove(move("g4h5"))
        session.takeBackWrongMove()
        assertNull(session.state.hintSquare) // no hint was asked for this move
    }

    @Test
    fun `asking for the same hint again changes nothing`() {
        val session = started(TestPuzzles.MATE_IN_TWO)
        session.hint()
        val before = session.state

        assertEquals(Square.H1, session.hint())

        assertEquals(before, session.state)
    }

    @Test
    fun `a hint is only given when it is the player's turn`() {
        val session = PuzzleSession(TestPuzzles.MATE_IN_TWO)
        assertNull(session.hint()) // the opponent's first move is still to come
        assertFalse(session.state.hintUsed)

        session.playOpponentMove()
        session.tryMove(move("h1h5"))
        assertNull(session.hint()) // the opponent's reply is waiting
        assertFalse(session.state.hintUsed)

        session.finish()
        assertNull(session.hint())
        assertFalse(session.state.hintUsed)
        assertEquals(PuzzleResult.WIN, session.state.result)
    }

    // ---- Show solution ----

    @Test
    fun `show solution is a loss at once and plays the remaining moves one at a time`() {
        val session = started(TestPuzzles.MATE_IN_TWO)
        val before = session.state

        assertTrue(session.showSolution())

        var state = session.state
        assertEquals(PuzzlePhase.SHOWING_SOLUTION, state.phase)
        assertTrue(state.solutionShown)
        assertEquals(PuzzleResult.LOSS, state.result)
        assertEquals(before.position, state.position)
        assertEquals(before.lastMove, state.lastMove)
        assertEquals(1, state.movesPlayed)

        assertEquals(move("h1h5"), session.playSolutionMove())
        state = session.state
        assertEquals(PuzzlePhase.SHOWING_SOLUTION, state.phase)
        assertEquals(move("h1h5"), state.lastMove)
        assertEquals(before.position.play(move("h1h5")), state.position)
        assertEquals(2, state.movesPlayed)

        assertEquals(move("g6h5"), session.playSolutionMove())
        assertEquals(PuzzlePhase.SHOWING_SOLUTION, session.state.phase)
        assertEquals(3, session.state.movesPlayed)

        assertEquals(move("b7g7"), session.playSolutionMove())
        state = session.state
        assertEquals(PuzzlePhase.FINISHED, state.phase)
        assertEquals(session.solution.positions.last(), state.position)
        assertEquals(move("b7g7"), state.lastMove)
        assertEquals(PuzzleResult.LOSS, state.result)
        assertTrue(state.solutionShown)
        assertEquals(1, state.tries)

        assertNull(session.playSolutionMove())
        assertEquals(state, session.state)
    }

    @Test
    fun `show solution before the opponent's first move plays that move too`() {
        val session = PuzzleSession(TestPuzzles.MATE_IN_TWO)

        assertTrue(session.showSolution())
        assertNull(session.state.lastMove)
        assertEquals(TestPuzzles.MATE_IN_TWO.fen, session.state.position.fen)
        assertEquals(PuzzleResult.LOSS, session.state.result)

        val played = generateSequence { session.playSolutionMove() }.toList()
        assertEquals(session.solution.moves, played)
        assertTrue(session.state.isFinished)
    }

    @Test
    fun `show solution while the opponent's reply is waiting starts with that reply`() {
        val session = started(TestPuzzles.MATE_IN_TWO)
        session.tryMove(move("h1h5"))

        assertTrue(session.showSolution())

        assertNull(session.playOpponentMove())
        assertEquals(move("g6h5"), session.playSolutionMove())
        assertEquals(move("b7g7"), session.playSolutionMove())
        assertTrue(session.state.isFinished)
        assertEquals(PuzzleResult.LOSS, session.state.result)
    }

    @Test
    fun `show solution takes a wrong move back first`() {
        val session = started(TestPuzzles.MATE_IN_TWO)
        val before = session.state
        session.tryMove(move("b3b4"))

        assertTrue(session.showSolution())

        assertEquals(PuzzlePhase.SHOWING_SOLUTION, session.state.phase)
        assertEquals(before.position, session.state.position)
        assertEquals(before.lastMove, session.state.lastMove)
        assertFalse(session.takeBackWrongMove())
        assertEquals(move("h1h5"), session.playSolutionMove())
        session.finish()
        assertEquals(2, session.state.tries)
        assertEquals(PuzzleResult.LOSS, session.state.result)
    }

    @Test
    fun `show solution on the last move plays just that move`() {
        val session = started(TestPuzzles.ONE_MOVE)

        assertTrue(session.showSolution())
        assertEquals(move("a7a8"), session.playSolutionMove())

        assertTrue(session.state.isFinished)
        assertNull(session.playSolutionMove())
    }

    @Test
    fun `while the solution is shown the player cannot move or ask for a hint`() {
        val session = started(TestPuzzles.MATE_IN_TWO)
        session.hint()
        session.showSolution()
        assertNull(session.state.hintSquare)
        val before = session.state

        assertEquals(MoveOutcome.REFUSED, session.tryMove(move("h1h5")))
        assertEquals(MoveOutcome.REFUSED, session.tryMove(move("b3b4")))
        assertNull(session.hint())
        assertNull(session.playOpponentMove())
        assertFalse(session.takeBackWrongMove())
        assertFalse(session.showSolution())

        assertEquals(before, session.state)
        assertEquals(0, session.state.wrongMoves)
    }

    @Test
    fun `show solution does nothing once the puzzle is finished`() {
        val session = PuzzleSession(TestPuzzles.MATE_IN_TWO)
        session.finish()
        val solved = session.state

        assertFalse(session.showSolution())

        assertEquals(solved, session.state)
        assertEquals(PuzzleResult.WIN, session.state.result)
        assertFalse(session.state.solutionShown)
    }

    // ---- The result ----

    private enum class Action { HINT, WRONG_MOVE, SHOW_SOLUTION }

    @Test
    fun `the worst thing that happens before the puzzle is solved decides the result`() {
        val hint = Action.HINT
        val wrong = Action.WRONG_MOVE
        val solution = Action.SHOW_SOLUTION
        // Every combination, in every order that can happen: nothing can follow "show solution".
        val cases = mapOf(
            emptyList<Action>() to PuzzleResult.WIN,
            listOf(hint) to PuzzleResult.DRAW,
            listOf(wrong) to PuzzleResult.LOSS,
            listOf(solution) to PuzzleResult.LOSS,
            listOf(hint, wrong) to PuzzleResult.LOSS,
            listOf(wrong, hint) to PuzzleResult.LOSS,
            listOf(hint, solution) to PuzzleResult.LOSS,
            listOf(wrong, solution) to PuzzleResult.LOSS,
            listOf(hint, wrong, solution) to PuzzleResult.LOSS,
            listOf(wrong, hint, solution) to PuzzleResult.LOSS,
        )
        for ((actions, expected) in cases) {
            val session = started(TestPuzzles.MATE_IN_TWO)
            var lossSeen = false
            for (action in actions) {
                when (action) {
                    Action.HINT -> assertEquals(Square.H1, session.hint(), "$actions")
                    Action.WRONG_MOVE -> {
                        assertEquals(MoveOutcome.WRONG, session.tryMove(move("b3b4")), "$actions")
                        assertTrue(session.takeBackWrongMove(), "$actions")
                    }
                    Action.SHOW_SOLUTION -> assertTrue(session.showSolution(), "$actions")
                }
                // A loss is known the moment it happens; nothing else is known before the end.
                lossSeen = lossSeen || action != Action.HINT
                assertEquals(if (lossSeen) PuzzleResult.LOSS else null, session.state.result, "$actions after $action")
            }
            session.finish()

            val state = session.state
            assertEquals(expected, state.result, "$actions")
            assertEquals(hint in actions, state.hintUsed, "$actions")
            assertEquals(solution in actions, state.solutionShown, "$actions")
            assertEquals(if (wrong in actions) 2 else 1, state.tries, "$actions")
        }
    }

    @Test
    fun `the same rule holds when things happen on a later move`() {
        fun secondMoveSession() = PuzzleSession(TestPuzzles.MATE_IN_TWO).also { it.playUpTo(3) }

        val hinted = secondMoveSession()
        assertEquals(Square.B7, hinted.hint())
        hinted.finish()
        assertEquals(PuzzleResult.DRAW, hinted.state.result)

        val shown = secondMoveSession()
        assertNull(shown.state.result)
        shown.showSolution()
        assertEquals(PuzzleResult.LOSS, shown.state.result)
        shown.finish()
        assertEquals(PuzzleResult.LOSS, shown.state.result)

        val hintedThenWrong = secondMoveSession()
        hintedThenWrong.hint()
        hintedThenWrong.tryMove(move("g4h5"))
        assertEquals(PuzzleResult.LOSS, hintedThenWrong.state.result)
        hintedThenWrong.finish()
        assertEquals(PuzzleResult.LOSS, hintedThenWrong.state.result)
        assertTrue(hintedThenWrong.state.hintUsed)
    }

    @Test
    fun `a win or a draw is known only when the puzzle is solved`() {
        val session = PuzzleSession(TestPuzzles.THREE_MOVES)
        val results = ArrayList<PuzzleResult?>()
        while (!session.state.isFinished) {
            results += session.state.result
            session.playUpTo(session.state.movesPlayed + 1)
        }

        assertEquals(List<PuzzleResult?>(6) { null }, results)
        assertEquals(PuzzleResult.WIN, session.state.result)
    }

    // ---- The machine itself ----

    @Test
    fun `a step that does not fit the phase does nothing`() {
        val session = PuzzleSession(TestPuzzles.MATE_IN_TWO)

        var before = session.state // the opponent is to move
        assertFalse(session.takeBackWrongMove())
        assertNull(session.playSolutionMove())
        assertEquals(before, session.state)

        session.playOpponentMove()
        before = session.state // the player is to move
        assertNull(session.playOpponentMove())
        assertFalse(session.takeBackWrongMove())
        assertNull(session.playSolutionMove())
        assertEquals(before, session.state)

        session.finish()
        before = session.state // finished
        assertNull(session.playOpponentMove())
        assertEquals(MoveOutcome.REFUSED, session.tryMove(move("g5h4")))
        assertFalse(session.takeBackWrongMove())
        assertNull(session.hint())
        assertFalse(session.showSolution())
        assertNull(session.playSolutionMove())
        assertEquals(before, session.state)
    }

    @Test
    fun `the same steps always lead to the same state`() {
        fun run(): List<PuzzleState> {
            val session = PuzzleSession(TestPuzzles.MATE_IN_TWO)
            val states = arrayListOf(session.state)
            session.playOpponentMove().also { states += session.state }
            session.hint().also { states += session.state }
            session.tryMove(move("b3b4")).also { states += session.state }
            session.takeBackWrongMove().also { states += session.state }
            session.tryMove(move("h1h5")).also { states += session.state }
            session.showSolution().also { states += session.state }
            session.playSolutionMove().also { states += session.state }
            session.playSolutionMove().also { states += session.state }
            return states
        }

        val first = run()
        assertEquals(first, run())
        assertEquals(9, first.toSet().size) // every step changed something
        assertTrue(first.last().isFinished)
    }

    @Test
    fun `an old state does not change when the session moves on`() {
        val session = PuzzleSession(TestPuzzles.MATE_IN_TWO)
        val atStart = session.state

        session.finish()

        assertEquals(PuzzlePhase.OPPONENT_TO_MOVE, atStart.phase)
        assertEquals(TestPuzzles.MATE_IN_TWO.fen, atStart.position.fen)
        assertNull(atStart.result)
    }

    @Test
    fun `the session offers the stored line for the analysis screen`() {
        val session = PuzzleSession(TestPuzzles.MATE_IN_TWO)

        assertEquals(listOf("h6g5", "h1h5", "g6h5", "b7g7"), session.solution.moves.map { it.uci })
        assertEquals(5, session.solution.positions.size)
        assertEquals(Position.fromFen(TestPuzzles.MATE_IN_TWO.fen), session.solution.positions[0])
    }

    @Test
    fun `a puzzle that cannot be played is refused when the session is made`() {
        val good = TestPuzzles.MATE_IN_TWO

        assertFailsWith<IllegalArgumentException> { PuzzleSession(good.copy(fen = "not a position")) }
        assertFailsWith<IllegalArgumentException> { PuzzleSession(good.copy(moves = listOf("h6g5", "h1h5", "g6h5"))) }
        assertFailsWith<IllegalArgumentException> { PuzzleSession(good.copy(moves = listOf("h6g5", "a1a2"))) }
        assertFailsWith<IllegalArgumentException> { PuzzleSession(good.copy(moves = emptyList())) }
    }
}

package io.github.osu87.chesspuzzles.core.puzzle

import io.github.osu87.chesspuzzles.core.chess.Color
import io.github.osu87.chesspuzzles.core.chess.Move
import io.github.osu87.chesspuzzles.core.chess.Position
import io.github.osu87.chesspuzzles.core.chess.Square
import io.github.osu87.chesspuzzles.core.model.Puzzle
import io.github.osu87.chesspuzzles.core.model.PuzzleResult

/** What a [PuzzleSession] is waiting for. */
enum class PuzzlePhase {
    /**
     * The opponent's next move is waiting to be shown: call [PuzzleSession.playOpponentMove]. A new
     * session starts here, with the opponent's first move still to come.
     */
    OPPONENT_TO_MOVE,

    /**
     * The player is to move: [PuzzleSession.tryMove], [PuzzleSession.hint] or
     * [PuzzleSession.showSolution].
     */
    PLAYER_TO_MOVE,

    /**
     * The player's wrong move is on the board. Show it marked as wrong, then call
     * [PuzzleSession.takeBackWrongMove].
     */
    WRONG_MOVE_SHOWN,

    /**
     * The player asked for the solution: call [PuzzleSession.playSolutionMove] for each remaining
     * move until the phase is [FINISHED].
     */
    SHOWING_SOLUTION,

    /** The last move is on the board: solved by the player, or shown to the end. */
    FINISHED,
}

/** What [PuzzleSession.tryMove] made of the player's move. */
enum class MoveOutcome {
    /**
     * Not a legal move, or it is not the player's turn. Nothing changed and it does not count as a
     * try: put the piece back.
     */
    REFUSED,

    /** A legal move that is not the solution. It is on the board until it is taken back. */
    WRONG,

    /** The right move, and the puzzle goes on: the opponent's reply is waiting. */
    CORRECT,

    /** The right move, or any checkmate, and the puzzle is finished. */
    SOLVED,
}

/**
 * Everything the screen needs to draw a [PuzzleSession] after a step. A state never changes; the
 * session replaces it.
 *
 * @property phase What the session is waiting for.
 * @property position What is on the board now. In [PuzzlePhase.WRONG_MOVE_SHOWN] that is the
 *   position after the wrong move.
 * @property lastMove The move that led to [position], for highlighting: the opponent's, the
 *   player's, or in [PuzzlePhase.WRONG_MOVE_SHOWN] the wrong move. Null only before the opponent's
 *   first move.
 * @property hintSquare The square of the piece to move, while a hint for the player's current move
 *   is showing; otherwise null.
 * @property movesPlayed How many moves of the puzzle are on the board, the opponent's included. A
 *   wrong move is not counted. It goes up by one at every step forward, so it can key animations.
 * @property wrongMoves How many wrong moves the player has made.
 * @property hintUsed True once the player has asked for a hint.
 * @property solutionShown True once the player has asked for the solution.
 * @property result The result for the rating, or null while it is still open. A loss is set by the
 *   very step that causes it (the first wrong move, or asking for the solution), so that the rating
 *   can be updated right then; a win or a draw is set when the puzzle is solved. Once set it never
 *   changes.
 */
data class PuzzleState(
    val phase: PuzzlePhase,
    val position: Position,
    val lastMove: Move?,
    val hintSquare: Square?,
    val movesPlayed: Int,
    val wrongMoves: Int,
    val hintUsed: Boolean,
    val solutionShown: Boolean,
    val result: PuzzleResult?,
) {
    /** How many tries the puzzle has taken so far: wrong moves + 1. */
    val tries: Int get() = wrongMoves + 1

    /** True when the last move is on the board and nothing is left to do. */
    val isFinished: Boolean get() = phase == PuzzlePhase.FINISHED
}

/**
 * One attempt at one puzzle, as a state machine. It has no clock and starts nothing by itself: the
 * caller decides when each step happens (after an animation, say), calls it, and draws [state].
 * Use it from one thread.
 *
 * ```
 * val session = PuzzleSession(puzzle)        // board turned to session.solverColor
 * session.playOpponentMove()                 // the opponent's first move; highlight state.lastMove
 * when (session.tryMove(move)) {             // the player moved a piece
 *     MoveOutcome.REFUSED -> {}              // not legal: put the piece back
 *     MoveOutcome.WRONG -> {}                // show it as wrong, then session.takeBackWrongMove()
 *     MoveOutcome.CORRECT -> {}              // then session.playOpponentMove()
 *     MoveOutcome.SOLVED -> {}               // state.isFinished; state.result is set
 * }
 * ```
 *
 * The rules:
 * - A move that is not legal is refused and changes nothing.
 * - The stored move is right. So is any move that gives checkmate, as on Lichess, and it ends the
 *   puzzle at once. Every other legal move is wrong, including promoting to a different piece.
 * - A wrong move stays on the board until [takeBackWrongMove], and then the player tries again
 *   from the same position. Tries are wrong moves + 1.
 * - The result for the rating is decided by the worst thing that happens before the puzzle is
 *   first solved or failed: a wrong move or [showSolution] is a loss, otherwise a [hint] makes it a
 *   draw, otherwise it is a win. After a loss the player can carry on to the end; that adds tries
 *   but the result stays a loss.
 *
 * To act on the result the moment it is decided, compare `state.result` before and after a call:
 * it goes from null to its value exactly once.
 *
 * @property puzzle The puzzle being solved.
 * @throws IllegalArgumentException if the puzzle cannot be played (see [SolutionLine.of]).
 */
class PuzzleSession(val puzzle: Puzzle) {

    /** The stored line played out: every position along it, for the analysis screen. */
    val solution: SolutionLine = SolutionLine.of(puzzle)

    /** The side the player has: turn the board so that this side is at the bottom. */
    val solverColor: Color get() = solution.solverColor

    /**
     * Where the session stands. It starts in [PuzzlePhase.OPPONENT_TO_MOVE] on the puzzle's stored
     * position, and is replaced by every call that does something.
     */
    var state: PuzzleState = PuzzleState(
        phase = PuzzlePhase.OPPONENT_TO_MOVE,
        position = solution.positions[0],
        lastMove = null,
        hintSquare = null,
        movesPlayed = 0,
        wrongMoves = 0,
        hintUsed = false,
        solutionShown = false,
        result = null,
    )
        private set

    /** The index in the solution of the player's move that the hint was given for, or -1. */
    private var hintedMove = -1

    /**
     * Plays the opponent's waiting move: the first move of the puzzle, or the reply to a correct
     * move. Afterwards it is the player's turn.
     *
     * @return The move played, or null (and nothing changes) unless the phase is
     *   [PuzzlePhase.OPPONENT_TO_MOVE].
     */
    fun playOpponentMove(): Move? {
        val before = state
        if (before.phase != PuzzlePhase.OPPONENT_TO_MOVE) return null
        return playStoredMove(before, PuzzlePhase.PLAYER_TO_MOVE)
    }

    /**
     * The player tries [move]. For a pawn reaching the last rank, [Move.promotion] must be set:
     * check [Position.isPromotion] first and ask the player which piece.
     *
     * @return What happened; see [MoveOutcome]. [MoveOutcome.REFUSED] also when the phase is not
     *   [PuzzlePhase.PLAYER_TO_MOVE].
     */
    fun tryMove(move: Move): MoveOutcome {
        val before = state
        if (before.phase != PuzzlePhase.PLAYER_TO_MOVE) return MoveOutcome.REFUSED
        val after = before.position.playOrNull(move) ?: return MoveOutcome.REFUSED

        val index = before.movesPlayed
        val isStoredMove = move == solution.moves[index]
        return when {
            after.isCheckmate || (isStoredMove && index == solution.moves.lastIndex) -> {
                state = before.copy(
                    phase = PuzzlePhase.FINISHED,
                    position = after,
                    lastMove = move,
                    hintSquare = null,
                    movesPlayed = index + 1,
                    result = before.result ?: if (before.hintUsed) PuzzleResult.DRAW else PuzzleResult.WIN,
                )
                MoveOutcome.SOLVED
            }

            isStoredMove -> {
                state = before.copy(
                    phase = PuzzlePhase.OPPONENT_TO_MOVE,
                    position = after,
                    lastMove = move,
                    hintSquare = null,
                    movesPlayed = index + 1,
                )
                MoveOutcome.CORRECT
            }

            else -> {
                state = before.copy(
                    phase = PuzzlePhase.WRONG_MOVE_SHOWN,
                    position = after,
                    lastMove = move,
                    hintSquare = null,
                    wrongMoves = before.wrongMoves + 1,
                    result = before.result ?: PuzzleResult.LOSS,
                )
                MoveOutcome.WRONG
            }
        }
    }

    /**
     * Takes the wrong move back: the board returns to the position before it, with the opponent's
     * last move highlighted again and any hint showing again, and it is the player's turn.
     *
     * @return False (and nothing changes) unless the phase is [PuzzlePhase.WRONG_MOVE_SHOWN].
     */
    fun takeBackWrongMove(): Boolean {
        val before = state
        if (before.phase != PuzzlePhase.WRONG_MOVE_SHOWN) return false
        val index = before.movesPlayed
        state = before.copy(
            phase = PuzzlePhase.PLAYER_TO_MOVE,
            position = solution.positions[index],
            lastMove = solution.moves[index - 1],
            hintSquare = if (hintedMove == index) solution.moves[index].from else null,
        )
        return true
    }

    /**
     * Gives a hint: the square of the piece the player should move. It stays in
     * [PuzzleState.hintSquare] until that move is made. Using a hint turns a win into a draw.
     *
     * @return The square, or null (and nothing changes) unless the phase is
     *   [PuzzlePhase.PLAYER_TO_MOVE].
     */
    fun hint(): Square? {
        val before = state
        if (before.phase != PuzzlePhase.PLAYER_TO_MOVE) return null
        val square = solution.moves[before.movesPlayed].from
        hintedMove = before.movesPlayed
        state = before.copy(hintSquare = square, hintUsed = true)
        return square
    }

    /**
     * The player gives up and asks for the solution. That is a loss, unless the result was already
     * decided. A wrong move still on the board is taken back. Then call [playSolutionMove] for each
     * remaining move, the opponent's and the player's alike.
     *
     * @return False (and nothing changes) when the puzzle is finished or the solution is already
     *   being shown.
     */
    fun showSolution(): Boolean {
        val before = state
        if (before.phase == PuzzlePhase.FINISHED || before.phase == PuzzlePhase.SHOWING_SOLUTION) return false
        val index = before.movesPlayed
        state = before.copy(
            phase = PuzzlePhase.SHOWING_SOLUTION,
            position = solution.positions[index],
            lastMove = if (index == 0) null else solution.moves[index - 1],
            hintSquare = null,
            solutionShown = true,
            result = before.result ?: PuzzleResult.LOSS,
        )
        return true
    }

    /**
     * Plays the next move of the solution after [showSolution]. After the last one the phase is
     * [PuzzlePhase.FINISHED].
     *
     * @return The move played, or null (and nothing changes) unless the phase is
     *   [PuzzlePhase.SHOWING_SOLUTION].
     */
    fun playSolutionMove(): Move? {
        val before = state
        if (before.phase != PuzzlePhase.SHOWING_SOLUTION) return null
        val isLast = before.movesPlayed == solution.moves.lastIndex
        return playStoredMove(before, if (isLast) PuzzlePhase.FINISHED else PuzzlePhase.SHOWING_SOLUTION)
    }

    private fun playStoredMove(before: PuzzleState, phaseAfter: PuzzlePhase): Move {
        val index = before.movesPlayed
        val move = solution.moves[index]
        state = before.copy(
            phase = phaseAfter,
            position = solution.positions[index + 1],
            lastMove = move,
            movesPlayed = index + 1,
        )
        return move
    }
}

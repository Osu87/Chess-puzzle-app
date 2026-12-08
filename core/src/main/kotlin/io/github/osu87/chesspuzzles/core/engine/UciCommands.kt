package io.github.osu87.chesspuzzles.core.engine

import io.github.osu87.chesspuzzles.core.chess.Move
import io.github.osu87.chesspuzzles.core.chess.Position

/** How long a `go` searches. */
sealed interface SearchLimit {
    /** `go depth N`: stop after depth [plies]. */
    data class Depth(val plies: Int) : SearchLimit {
        init { require(plies > 0) { "Depth must be positive: $plies" } }
    }

    /** `go movetime N`: stop after [millis] milliseconds. */
    data class MoveTime(val millis: Long) : SearchLimit {
        init { require(millis > 0) { "Move time must be positive: $millis" } }
    }

    /** `go infinite`: search until `stop`. */
    object Infinite : SearchLimit {
        override fun toString(): String = "Infinite"
    }
}

/**
 * The lines the app sends to a UCI engine, without the line break. Each must be written to the
 * engine's stdin followed by `\n`.
 *
 * Stockfish 19 exits on an illegal move or a bad FEN, so [position] only takes a [Position] (whose
 * FEN is always valid) and checks every move before it is sent.
 */
object UciCommands {
    const val UCI = "uci"
    const val IS_READY = "isready"
    const val UCI_NEW_GAME = "ucinewgame"
    const val STOP = "stop"
    const val QUIT = "quit"

    /**
     * `setoption name <name> value <value>`, or without `value` for a button option.
     *
     * @throws IllegalArgumentException if [name] is blank or either contains a line break.
     */
    fun setOption(name: String, value: String? = null): String {
        require(name.isNotBlank()) { "Option name is blank" }
        require(name.none { it == '\n' || it == '\r' }) { "Line break in option name" }
        require(value == null || value.none { it == '\n' || it == '\r' }) { "Line break in option value" }
        return if (value == null) "setoption name $name" else "setoption name $name value $value"
    }

    /**
     * `position fen <fen>`, or `position fen <fen> moves <m1> <m2> …` when [moves] is not empty
     * (sending moves rather than the final FEN lets the engine see repetitions).
     *
     * @throws IllegalArgumentException if a move is not legal when its turn comes.
     */
    fun position(position: Position, moves: List<Move> = emptyList()): String {
        var current = position
        for (move in moves) current = current.play(move)
        if (moves.isEmpty()) return "position fen ${position.fen}"
        return "position fen ${position.fen} moves ${moves.joinToString(" ") { it.uci }}"
    }

    /** `go depth N`, `go movetime N` or `go infinite`. */
    fun go(limit: SearchLimit): String = when (limit) {
        is SearchLimit.Depth -> "go depth ${limit.plies}"
        is SearchLimit.MoveTime -> "go movetime ${limit.millis}"
        SearchLimit.Infinite -> "go infinite"
    }
}

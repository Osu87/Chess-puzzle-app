package io.github.osu87.chesspuzzles.core.engine

import io.github.osu87.chesspuzzles.core.chess.Move

/**
 * One line printed by a UCI engine such as Stockfish, as read by [UciMessage.parse].
 *
 * Only the messages the app needs have a type. Everything else (the start-up banner,
 * `info string …`, `No such option: …`, malformed lines) parses to null and is meant to be ignored.
 */
sealed interface UciMessage {

    /** `id name Stockfish 19` or `id author …`: [key] is `name` or `author`. */
    data class Id(val key: String, val value: String) : UciMessage

    /**
     * `option name Hash type spin default 16 min 1 max 33554432`: an option the engine accepts
     * through `setoption`. [default] is `""` for the engine's `<empty>`; [min] and [max] are set
     * for spin options, [vars] for combo options.
     */
    data class Option(
        val name: String,
        val type: OptionType,
        val default: String? = null,
        val min: Long? = null,
        val max: Long? = null,
        val vars: List<String> = emptyList(),
    ) : UciMessage

    /** `uciok`: the engine has listed its id and options. */
    object UciOk : UciMessage {
        override fun toString(): String = "UciOk"
    }

    /** `readyok`: the answer to `isready`. */
    object ReadyOk : UciMessage {
        override fun toString(): String = "ReadyOk"
    }

    /**
     * `bestmove e2e4 ponder c7c5`: the search has ended. Every `go` gets exactly one.
     *
     * @property move The best move, or null for `bestmove (none)`: the side to move has no legal
     *   move (checkmate or stalemate).
     * @property ponder The expected reply, when the engine gives one.
     */
    data class BestMove(val move: Move?, val ponder: Move? = null) : UciMessage

    /**
     * An `info` line during a search. Fields the line does not have are null (or empty for [pv]).
     *
     * @property score From the point of view of the side to move, as UCI defines it. See
     *   [Evaluation.of] for White's point of view.
     * @property multiPv Which line this is when MultiPV is above 1 (1 is the best). Stockfish always
     *   prints it; null when an engine leaves it out, which means 1.
     * @property wdl Win/draw/loss per mille for the side to move, only with `UCI_ShowWDL` on.
     * @property pv The principal variation in UCI moves. Not checked for legality: see
     *   [AnalysisLine].
     */
    data class Info(
        val depth: Int? = null,
        val selDepth: Int? = null,
        val multiPv: Int? = null,
        val score: UciScore? = null,
        val nodes: Long? = null,
        val nps: Long? = null,
        val timeMs: Long? = null,
        val wdl: Wdl? = null,
        val pv: List<Move> = emptyList(),
    ) : UciMessage

    /** The `type` of a UCI option. */
    enum class OptionType { CHECK, SPIN, COMBO, BUTTON, STRING }

    companion object {
        /**
         * Reads one line of engine output. Returns null for anything that is not one of the
         * messages above or is malformed; never throws.
         */
        fun parse(line: String): UciMessage? {
            val tokens = line.trim().split(WHITESPACE)
            return when (tokens[0]) {
                "id" -> parseId(tokens)
                "option" -> parseOption(tokens)
                "uciok" -> if (tokens.size == 1) UciOk else null
                "readyok" -> if (tokens.size == 1) ReadyOk else null
                "bestmove" -> parseBestMove(tokens)
                "info" -> parseInfo(tokens)
                else -> null
            }
        }
    }
}

/** A UCI score: from the side to move's point of view, possibly only a bound. */
sealed interface UciScore {
    val bound: ScoreBound

    /** `score cp 25`: a quarter of a pawn better for the side to move. */
    data class Centipawns(val value: Int, override val bound: ScoreBound = ScoreBound.EXACT) : UciScore

    /**
     * `score mate 3`: the side to move mates in 3 moves; `mate -2`: it is mated in 2. `mate 0` means
     * it is checkmated already.
     */
    data class Mate(val moves: Int, override val bound: ScoreBound = ScoreBound.EXACT) : UciScore
}

/**
 * Whether a score is exact or, while the engine is still searching that depth, only a bound
 * (`lowerbound`: at least this good, `upperbound`: at most this good).
 */
enum class ScoreBound { EXACT, LOWER, UPPER }

/** Win, draw and loss chances in per mille (they add up to 1000), from the point of view named where it is used. */
data class Wdl(val win: Int, val draw: Int, val loss: Int) {
    /** The same chances seen from the other side. */
    fun flipped(): Wdl = Wdl(loss, draw, win)
}

private val WHITESPACE = Regex("\\s+")

private fun parseId(tokens: List<String>): UciMessage? {
    if (tokens.size < 3) return null
    return UciMessage.Id(tokens[1], tokens.drop(2).joinToString(" "))
}

private val OPTION_KEYS = setOf("name", "type", "default", "min", "max", "var")

private fun parseOption(tokens: List<String>): UciMessage? {
    var name: String? = null
    var type: UciMessage.OptionType? = null
    var default: String? = null
    var min: Long? = null
    var max: Long? = null
    val vars = ArrayList<String>()
    var i = 1
    while (i < tokens.size) {
        val key = tokens[i]
        if (key !in OPTION_KEYS) return null
        var end = i + 1
        while (end < tokens.size && tokens[end] !in OPTION_KEYS) end++
        val value = tokens.subList(i + 1, end).joinToString(" ")
        when (key) {
            "name" -> name = value
            "type" -> type = UciMessage.OptionType.values().firstOrNull { it.name.lowercase() == value }
                ?: return null
            "default" -> default = if (value == "<empty>") "" else value
            "min" -> min = value.toLongOrNull() ?: return null
            "max" -> max = value.toLongOrNull() ?: return null
            "var" -> vars += value
        }
        i = end
    }
    if (name.isNullOrEmpty() || type == null) return null
    return UciMessage.Option(name, type, default, min, max, vars)
}

private fun parseBestMove(tokens: List<String>): UciMessage? {
    if (tokens.size < 2) return null
    val move = if (tokens[1] == "(none)") null else Move.fromUciOrNull(tokens[1]) ?: return null
    var ponder: Move? = null
    if (tokens.size >= 4 && tokens[2] == "ponder") ponder = Move.fromUciOrNull(tokens[3])
    return UciMessage.BestMove(move, ponder)
}

/** Keys of an info line followed by exactly one value that we do not keep. */
private val SKIPPED_INFO_KEYS = setOf("hashfull", "tbhits", "sbhits", "cpuload", "currmove", "currmovenumber")

private fun parseInfo(tokens: List<String>): UciMessage? {
    var depth: Int? = null
    var selDepth: Int? = null
    var multiPv: Int? = null
    var score: UciScore? = null
    var nodes: Long? = null
    var nps: Long? = null
    var time: Long? = null
    var wdl: Wdl? = null
    val pv = ArrayList<Move>()
    var i = 1
    fun int(at: Int): Int? = tokens.getOrNull(at)?.toIntOrNull()
    fun long(at: Int): Long? = tokens.getOrNull(at)?.toLongOrNull()
    while (i < tokens.size) {
        when (tokens[i]) {
            "string" -> return null
            "depth" -> { depth = int(i + 1) ?: return null; i += 2 }
            "seldepth" -> { selDepth = int(i + 1) ?: return null; i += 2 }
            "multipv" -> { multiPv = int(i + 1) ?: return null; i += 2 }
            "nodes" -> { nodes = long(i + 1) ?: return null; i += 2 }
            "nps" -> { nps = long(i + 1) ?: return null; i += 2 }
            "time" -> { time = long(i + 1) ?: return null; i += 2 }
            "score" -> {
                val value = int(i + 2) ?: return null
                val bound = when (tokens.getOrNull(i + 3)) {
                    "lowerbound" -> ScoreBound.LOWER
                    "upperbound" -> ScoreBound.UPPER
                    else -> ScoreBound.EXACT
                }
                score = when (tokens[i + 1]) {
                    "cp" -> UciScore.Centipawns(value, bound)
                    "mate" -> UciScore.Mate(value, bound)
                    else -> return null
                }
                i += if (bound == ScoreBound.EXACT) 3 else 4
            }
            "wdl" -> {
                wdl = Wdl(int(i + 1) ?: return null, int(i + 2) ?: return null, int(i + 3) ?: return null)
                i += 4
            }
            "pv" -> {
                i++
                while (i < tokens.size) {
                    val move = Move.fromUciOrNull(tokens[i]) ?: break
                    pv += move
                    i++
                }
            }
            // The rest of the line is a list of moves we do not use.
            "refutation", "currline" -> break
            in SKIPPED_INFO_KEYS -> i += 2
            else -> i++
        }
    }
    return UciMessage.Info(depth, selDepth, multiPv, score, nodes, nps, time, wdl, pv)
}

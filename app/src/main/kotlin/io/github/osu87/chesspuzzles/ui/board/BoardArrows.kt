package io.github.osu87.chesspuzzles.ui.board

import androidx.compose.runtime.Immutable

/*
 * Arrows the player draws on the board to picture moves (TODO.md, v1.0.0). They are the board's
 * own: never saved, never told to the caller, and not moves. Plain Kotlin, so the set of arrows and
 * the gesture that draws them are tested on the JVM; ChessBoard.kt feeds the gesture its touches
 * and ArrowLayer draws the result.
 */

/** Which gesture starts an arrow on a piece (Settings > Board > Draw arrows with). */
enum class ArrowStart(val byHold: Boolean, val byDoubleTap: Boolean) {
    /** Holding the piece down for the system's long-press time. */
    Hold(byHold = true, byDoubleTap = false),

    /** Tapping the piece twice within the system's double-tap time. */
    DoubleTap(byHold = false, byDoubleTap = true),

    /** Either. */
    Both(byHold = true, byDoubleTap = true),
}

/** A straight arrow from the middle of [from] to [to]. The two squares differ. */
@Immutable
data class BoardArrow(val from: Square, val to: Square) {
    init {
        require(from != to) { "An arrow needs two squares: $from" }
    }

    /** "e2e4", as in the board's test semantics. */
    override fun toString(): String = from.name + to.name
}

/** The arrows on a board, in the order they were drawn (the newest is drawn on top). */
@Immutable
data class BoardArrows(val arrows: List<BoardArrow> = emptyList()) {

    val size: Int get() = arrows.size

    fun isEmpty(): Boolean = arrows.isEmpty()

    operator fun contains(arrow: BoardArrow): Boolean = arrow in arrows

    /** These arrows with [arrow] added, or taken away if it is already here: drawing one twice removes it. */
    fun toggle(arrow: BoardArrow): BoardArrows =
        if (arrow in arrows) BoardArrows(arrows - arrow) else BoardArrows(arrows + arrow)

    companion object {
        val None = BoardArrows()
    }
}

/** Where arrow drawing is: not started, started on a piece, or following a finger from it. */
sealed interface ArrowPhase {
    /** Touches move pieces as usual. */
    data object Idle : ArrowPhase

    /**
     * Started on the piece on [from] (by a hold or a double tap). The next touch draws an arrow from
     * [from] to where it ends; [to] is the square under that finger so far, or null.
     */
    data class Armed(val from: Square, val to: Square? = null) : ArrowPhase
}

/**
 * The gesture that draws arrows, as a state machine fed by the board's touch handling. It decides
 * nothing about moves: the board asks it first, and moves the piece as before whenever it says no.
 *
 * - **Hold** ([ArrowStart.byHold]): a press on a piece, of either side, kept still for the
 *   long-press time arms it ([held]). A press that moves before then is a drag, as before.
 * - **Double tap** ([ArrowStart.byDoubleTap]): a second tap on the same piece that goes down within
 *   the double-tap time of the first one coming up arms it ([tapped]). The first tap has already
 *   done what a tap does, at once: nothing waits to see whether a second one comes.
 * - **Armed**: the next touch belongs to the arrow ([release]). Ending on another square toggles
 *   the arrow from the piece to that square (a tap there, or a drag from anywhere). Ending on the
 *   piece's own square backs out, except for the hold that armed it: lifting that finger where it
 *   went down leaves arrow drawing armed. Ending off the board backs out.
 * - [reset] (the position changed, or a move was played) backs out and forgets the last tap.
 */
class ArrowGestures(start: ArrowStart? = null) {

    /** The gesture that arms arrow drawing, or null for a board that takes no arrows. */
    var start: ArrowStart? = start
        set(value) {
            field = value
            if (value == null) reset()
        }

    var phase: ArrowPhase = ArrowPhase.Idle
        private set

    /** The square arrow drawing started on, or null while idle. */
    val armedFrom: Square? get() = (phase as? ArrowPhase.Armed)?.from

    /** True if the next touch draws an arrow rather than moving a piece. */
    val isArmed: Boolean get() = phase is ArrowPhase.Armed

    private var lastTap: Square? = null
    private var lastTapUpMillis = 0L

    /** Whether to time a press on a square with [hasPiece] for a hold. */
    fun watchesHold(hasPiece: Boolean): Boolean = start?.byHold == true && hasPiece && !isArmed

    /** The press on [square] has been held still for the long-press time. True if that armed arrow drawing. */
    fun held(square: Square, hasPiece: Boolean): Boolean {
        if (!watchesHold(hasPiece)) return false
        arm(square)
        return true
    }

    /**
     * A tap on [square] while not armed: the finger went down at [downMillis] and came up at
     * [upMillis]. True if it was the second tap of a double tap on a piece, which arms arrow
     * drawing instead of doing what a tap does; false if the board should handle it as a tap.
     */
    fun tapped(square: Square, hasPiece: Boolean, downMillis: Long, upMillis: Long, doubleTapMillis: Long): Boolean {
        val second = start?.byDoubleTap == true && hasPiece && !isArmed &&
            lastTap == square && downMillis - lastTapUpMillis in 0..doubleTapMillis
        if (second) {
            arm(square)
            return true
        }
        lastTap = square
        lastTapUpMillis = upMillis
        return false
    }

    /** A touch that was not a tap (a drag): the next tap is a first one again. */
    fun notATap() {
        lastTap = null
    }

    /** While armed, the finger drawing the arrow is over [square], or off the board (null). */
    fun pointAt(square: Square?) {
        val armed = phase as? ArrowPhase.Armed ?: return
        phase = armed.copy(to = square)
    }

    /**
     * The touch drawing the arrow came up over [square] (null off the board). [armingTouch] is true
     * for the hold that armed it. Returns the arrow to toggle, or null if none was drawn.
     */
    fun release(square: Square?, armingTouch: Boolean): BoardArrow? {
        val from = armedFrom ?: return null
        return when {
            square == null -> {
                phase = ArrowPhase.Idle
                null
            }
            square == from -> {
                phase = if (armingTouch) ArrowPhase.Armed(from) else ArrowPhase.Idle
                null
            }
            else -> {
                phase = ArrowPhase.Idle
                BoardArrow(from, square)
            }
        }
    }

    /** Back to idle, forgetting the last tap: the position changed or a move was played. */
    fun reset() {
        phase = ArrowPhase.Idle
        lastTap = null
    }

    private fun arm(square: Square) {
        phase = ArrowPhase.Armed(square)
        lastTap = null
    }
}

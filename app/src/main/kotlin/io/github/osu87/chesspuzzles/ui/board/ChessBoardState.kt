package io.github.osu87.chesspuzzles.ui.board

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset

/** A piece being dragged: the square it was picked up from, and the piece. */
internal class Drag(val from: Square, val piece: Piece)

/** An open promotion chooser: the pawn of [color] has been put on [to], and [before] is the position to go back to. */
internal class PromotionChoice(val from: Square, val to: Square, val color: PieceColor, val before: BoardPosition)

/**
 * A piece on its way to [to]. It starts where its square would be at ([fromFile], [fromRank]),
 * which need not be whole numbers (a piece let go in mid-drag), drawn [fromScale] times its size.
 *
 * @property piece what is drawn on the way
 * @property lands what stands on [to] once it has arrived: another piece for a promotion
 */
internal class Flight(
    val piece: Piece,
    val lands: Piece,
    val fromFile: Float,
    val fromRank: Float,
    val to: Square,
    val fromScale: Float = 1f,
) {
    fun file(progress: Float): Float = fromFile + (to.file - fromFile) * progress
    fun rank(progress: Float): Float = fromRank + (to.rank - fromRank) * progress
    fun scale(progress: Float): Float = fromScale + (1f - fromScale) * progress
}

/** Pieces that move together: [flights] slide while [fades] fade out, as [progress] runs from 0 to 1. */
internal class AnimationBatch(val flights: List<Flight>, val fades: List<Removal>) {
    val progress = Animatable(0f)

    /** True if the piece standing on [square] is in flight, and so is not to be drawn on the square. */
    fun covers(square: Square): Boolean = flights.any { it.to == square }
}

/** How the board reads a touch, decided when the finger goes down. */
internal sealed interface Down {
    /** Not the board's business: it is locked, or waiting. */
    data object Ignored : Down

    /** On a piece the user may move. It is now selected; [wasSelected] says whether it already was. */
    data class OnPiece(val wasSelected: Boolean) : Down

    /** Anywhere else. Lifting the finger on the same square is a tap. */
    data object Elsewhere : Down
}

/**
 * Everything the board remembers between frames, and what each touch does to it.
 *
 * The board draws [shown]. That is the caller's position, plus the move the user has just made
 * for as long as the caller has not answered with a new position. Working from what is shown is
 * what keeps a move the user made by hand from being animated a second time: when the caller's
 * new position arrives, it is compared with [shown], where the piece already stands on its new
 * square.
 */
@Stable
internal class ChessBoardState(initial: BoardPosition) {

    // The caller's parameters, refreshed on every composition.
    var bottomSide by mutableStateOf(PieceColor.White)
        private set
    var movableSide: PieceColor? by mutableStateOf(null)
        private set
    private var legalDestinations by mutableStateOf<(Square) -> Set<Square>>({ emptySet() })
    private var isPromotion by mutableStateOf<(Square, Square) -> Boolean>({ _, _ -> false })
    private var onMove by mutableStateOf<(BoardMove) -> Unit>({})
    private var animate by mutableStateOf(true)
    private var onArrowStart by mutableStateOf<() -> Unit>({})

    /** The position the caller last passed in. */
    private var source by mutableStateOf(initial)

    /** The position on screen. */
    var shown by mutableStateOf(initial)
        private set

    /** True from the user's move until the caller's next position. The board takes no moves meanwhile. */
    private var awaitingAnswer by mutableStateOf(false)

    var selected: Square? by mutableStateOf(null)
        private set

    /** Where the selected piece may go. */
    var destinations: Set<Square> by mutableStateOf(emptySet())
        private set

    var drag: Drag? by mutableStateOf(null)
        private set

    /** The finger's place during a drag, in the board's pixels. Read only while drawing. */
    var dragPointer by mutableStateOf(Offset.Zero)
        private set

    /** The square under the finger during a drag, or null when the finger is off the board. */
    var dragTarget: Square? by mutableStateOf(null)
        private set

    var promotion: PromotionChoice? by mutableStateOf(null)
        private set

    var batch: AnimationBatch? by mutableStateOf(null)
        private set

    /** The arrows the player has drawn on the position shown. */
    var arrows by mutableStateOf(BoardArrows.None)
        private set

    /** The square arrow drawing has started on (by a hold or a double tap), or null. */
    var arrowFrom: Square? by mutableStateOf(null)
        private set

    /** While an arrow is being drawn, the square under the finger. Read only while drawing. */
    var arrowTo: Square? by mutableStateOf(null)
        private set

    /** Hold, double tap and the touches after them: see [ArrowGestures]. */
    private val arrowGestures = ArrowGestures()

    /** Goes up whenever a touch in progress stops counting: a gesture that began earlier is dropped. */
    var epoch by mutableIntStateOf(0)
        private set

    /** True if the user may move a piece now. */
    val interactive: Boolean get() = movableSide != null && !awaitingAnswer && promotion == null

    /** True if the player may draw arrows now: on any board given an [ArrowStart], even a locked one. */
    val arrowsOn: Boolean get() = arrowGestures.start != null && promotion == null

    /**
     * Takes in the caller's parameters. Called during composition, before anything reads the
     * state, so that a new position is on screen in the very frame it arrives in.
     */
    fun update(
        position: BoardPosition,
        bottomSide: PieceColor,
        movableSide: PieceColor?,
        legalDestinations: (Square) -> Set<Square>,
        isPromotion: (Square, Square) -> Boolean,
        onMove: (BoardMove) -> Unit,
        animate: Boolean,
        arrowStart: ArrowStart? = null,
        onArrowStart: () -> Unit = {},
    ) {
        this.bottomSide = bottomSide
        this.onArrowStart = onArrowStart
        this.legalDestinations = legalDestinations
        this.isPromotion = isPromotion
        this.onMove = onMove
        this.animate = animate
        // Without observation: these reads must not make the whole board recompose when, say, the
        // selection changes.
        Snapshot.withoutReadObservation {
            if (!animate && batch != null) batch = null
            if (arrowStart != arrowGestures.start) {
                arrowGestures.start = arrowStart
                if (arrowStart == null) clearArrows() else syncArrows()
            }
            if (position != source) showFromOutside(position)
            if (movableSide != this.movableSide) {
                this.movableSide = movableSide
                val square = selected
                if (square != null && shown[square]?.color != movableSide) {
                    clearSelection()
                    dropDrag()
                }
            }
        }
    }

    /** The caller's position has changed: show it, sliding the pieces that moved. */
    private fun showFromOutside(position: BoardPosition) {
        val diff = if (animate) diffPositions(shown, position) else null
        source = position
        shown = position
        awaitingAnswer = false
        promotion = null
        clearSelection()
        dropDrag()
        // Arrows belong to the position they were drawn on.
        clearArrows()
        when {
            diff == null -> batch = null
            // Nothing to animate: the user's own move, answered. A slide begun by a tap carries on.
            diff.isEmpty -> Unit
            else -> startBatch(
                diff.slides.map { slide ->
                    Flight(
                        piece = slide.piece,
                        lands = position.pieces.getValue(slide.to),
                        fromFile = slide.from.file.toFloat(),
                        fromRank = slide.from.rank.toFloat(),
                        to = slide.to,
                    )
                },
                diff.removals,
            )
        }
    }

    // --- Touches ---

    /** The finger went down on [square]. */
    fun onDown(square: Square): Down {
        if (!interactive) return Down.Ignored
        if (selected != null && square in destinations) return Down.Elsewhere
        if (shown[square]?.color != movableSide) return Down.Elsewhere
        val wasSelected = selected == square
        if (!wasSelected) select(square)
        return Down.OnPiece(wasSelected)
    }

    /** The finger came up on the piece it went down on, without dragging it. */
    fun onPieceTapped(wasSelected: Boolean) {
        if (wasSelected) clearSelection()
    }

    /**
     * A tap on [square] that did not start on one of the user's pieces, or a screen reader's
     * click on any square: move the selected piece there, select the piece on it, or let go of
     * the selection.
     */
    fun onTap(square: Square) {
        if (!interactive) return
        val from = selected
        when {
            from != null && square in destinations -> userMove(from, square, dropped = false)
            shown[square]?.color == movableSide -> if (from == square) clearSelection() else select(square)
            else -> clearSelection()
        }
    }

    /** The finger has moved far enough for a drag: the piece on [from] leaves its square. */
    fun startDrag(from: Square, pointer: Offset) {
        arrowGestures.notATap()
        val piece = shown[from] ?: return
        drag = Drag(from, piece)
        dragPointer = pointer
        dragTarget = from
    }

    /** The finger moved to [pointer], over [target]. */
    fun dragTo(pointer: Offset, target: Square?) {
        dragPointer = pointer
        dragTarget = target
    }

    /**
     * The finger came up over [target]. A legal square gets the piece. Anywhere else, the piece
     * goes back from ([dropFile], [dropRank]), which is where it was drawn at that moment.
     */
    fun endDrag(target: Square?, dropFile: Float, dropRank: Float) {
        val dragged = drag ?: return
        drag = null
        dragTarget = null
        if (target != null && target != dragged.from && interactive && target in destinations) {
            userMove(dragged.from, target, dropped = true)
            return
        }
        // Put back on its own square, the piece stays selected. Dropped anywhere else, it does not.
        if (target != dragged.from) clearSelection()
        if (animate) {
            startBatch(
                listOf(Flight(dragged.piece, dragged.piece, dropFile, dropRank, dragged.from, DRAG_SCALE)),
                emptyList(),
            )
        }
    }

    /** The touch was taken away in mid-drag: the piece is back on its square at once. */
    fun cancelDrag() {
        drag = null
        dragTarget = null
    }

    // --- Arrows ---

    /** True if the touch going down now draws an arrow, rather than moving a piece. */
    val drawsArrow: Boolean get() = arrowsOn && arrowGestures.isArmed

    /** Whether a press on [square] is to be timed for a hold that starts an arrow. */
    fun watchesHold(square: Square): Boolean = arrowsOn && arrowGestures.watchesHold(shown[square] != null)

    /** A press on [square] was kept still for the long-press time. True if arrow drawing started. */
    fun onHeld(square: Square): Boolean {
        if (!arrowsOn || !arrowGestures.held(square, shown[square] != null)) return false
        arrowStarted()
        return true
    }

    /**
     * A tap on [square] that did not start on one of the user's pieces, from a finger that went down
     * at [downMillis] and came up at [upMillis]: the second tap of a double tap starts an arrow, and
     * anything else is an ordinary tap ([onTap]).
     */
    fun onTapUp(square: Square, downMillis: Long, upMillis: Long, doubleTapMillis: Long) {
        if (doubleTapped(square, downMillis, upMillis, doubleTapMillis)) return
        onTap(square)
    }

    /** As [onTapUp], for a tap on one of the user's pieces ([onPieceTapped]). */
    fun onPieceTapUp(square: Square, wasSelected: Boolean, downMillis: Long, upMillis: Long, doubleTapMillis: Long) {
        if (doubleTapped(square, downMillis, upMillis, doubleTapMillis)) return
        onPieceTapped(wasSelected)
    }

    /** While drawing an arrow, the finger is over [square], or off the board (null). */
    fun pointArrowAt(square: Square?) {
        arrowGestures.pointAt(square)
        syncArrows()
    }

    /** The finger drawing an arrow came up over [square]; [armingTouch] if it is the hold that started it. */
    fun releaseArrow(square: Square?, armingTouch: Boolean) {
        arrowGestures.release(square, armingTouch)?.let { arrows = arrows.toggle(it) }
        syncArrows()
    }

    /** The touch drawing an arrow was taken away: arrow drawing stops, and no arrow is drawn. */
    fun cancelArrow() {
        if (arrowGestures.isArmed) arrowGestures.reset()
        syncArrows()
    }

    private fun doubleTapped(square: Square, downMillis: Long, upMillis: Long, doubleTapMillis: Long): Boolean {
        if (!arrowsOn) return false
        if (!arrowGestures.tapped(square, shown[square] != null, downMillis, upMillis, doubleTapMillis)) return false
        arrowStarted()
        return true
    }

    private fun arrowStarted() {
        clearSelection()
        syncArrows()
        onArrowStart()
    }

    private fun clearArrows() {
        arrowGestures.reset()
        arrows = BoardArrows.None
        syncArrows()
    }

    private fun syncArrows() {
        val phase = arrowGestures.phase as? ArrowPhase.Armed
        arrowFrom = phase?.from
        arrowTo = phase?.to
    }

    // --- Promotion ---

    fun choosePromotion(type: PieceType) {
        val choice = promotion ?: return
        promotion = null
        shown = shown.withPiece(choice.to, Piece(choice.color, type))
        awaitingAnswer = true
        onMove(BoardMove(choice.from, choice.to, type))
    }

    fun cancelPromotion() {
        val choice = promotion ?: return
        promotion = null
        shown = choice.before
        if (animate) {
            val pawn = Piece(choice.color, PieceType.Pawn)
            startBatch(
                listOf(Flight(pawn, pawn, choice.to.file.toFloat(), choice.to.rank.toFloat(), choice.from)),
                emptyList(),
            )
        }
    }

    // --- Animation ---

    /** The animation [finished] has run to its end. */
    fun onBatchFinished(finished: AnimationBatch) {
        if (batch === finished) batch = null
    }

    // --- Inside ---

    private fun select(square: Square) {
        selected = square
        destinations = legalDestinations(square)
    }

    private fun clearSelection() {
        selected = null
        destinations = emptySet()
    }

    private fun dropDrag() {
        drag = null
        dragTarget = null
        epoch++
    }

    /**
     * The user moves the piece on [from] to [to]: by letting go of it there ([dropped]) or by
     * tapping. The piece is shown on [to] straight away. Then either the caller is told, or the
     * promotion chooser opens and the caller is told once a piece is chosen.
     */
    private fun userMove(from: Square, to: Square, dropped: Boolean) {
        val piece = shown[from] ?: return
        val captured = shown[to]
        val before = shown
        val promotes = isPromotion(from, to)
        clearSelection()
        clearArrows()
        shown = before.withMove(from, to)
        if (animate && !dropped && !promotes) {
            startBatch(
                listOf(Flight(piece, piece, from.file.toFloat(), from.rank.toFloat(), to)),
                listOfNotNull(captured?.let { Removal(it, to) }),
            )
        } else {
            // Stop anything that was heading for either square.
            startBatch(emptyList(), emptyList())
        }
        if (promotes) {
            promotion = PromotionChoice(from, to, piece.color, before)
        } else {
            awaitingAnswer = true
            onMove(BoardMove(from, to))
        }
    }

    /**
     * Starts [flights] and [fades] together. Pieces still in the air from the animation before
     * carry on from where they are, unless the position has moved on without them.
     */
    private fun startBatch(flights: List<Flight>, fades: List<Removal>) {
        val carried = batch?.let { old ->
            val progress = old.progress.value
            old.flights
                .filter { flight ->
                    progress < 1f && shown[flight.to] == flight.lands && flights.none { it.to == flight.to }
                }
                .map { Flight(it.piece, it.lands, it.file(progress), it.rank(progress), it.to, it.scale(progress)) }
        }.orEmpty()
        val all = carried + flights
        batch = if (all.isEmpty() && fades.isEmpty()) null else AnimationBatch(all, fades)
    }

    companion object {
        /** How much larger a piece is drawn while it is dragged. */
        const val DRAG_SCALE = 1.5f

        /** How far above the finger the dragged piece's centre is, in squares, so the finger does not hide it. */
        const val DRAG_LIFT = 0.75f
    }
}

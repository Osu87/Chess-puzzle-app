package io.github.osu87.chesspuzzles.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.osu87.chesspuzzles.R
import io.github.osu87.chesspuzzles.ui.board.BoardHighlights
import io.github.osu87.chesspuzzles.ui.board.BoardMove
import io.github.osu87.chesspuzzles.ui.board.BoardPosition
import io.github.osu87.chesspuzzles.ui.board.BoardTheme
import io.github.osu87.chesspuzzles.ui.board.ChessBoard
import io.github.osu87.chesspuzzles.ui.board.GlyphPieceSet
import io.github.osu87.chesspuzzles.ui.board.Piece
import io.github.osu87.chesspuzzles.ui.board.PieceColor
import io.github.osu87.chesspuzzles.ui.board.PieceSetCatalog
import io.github.osu87.chesspuzzles.ui.board.PieceType
import io.github.osu87.chesspuzzles.ui.board.Square
import io.github.osu87.chesspuzzles.ui.board.SvgPieceSet
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A screen for trying the board out by hand, reached from Settings in debug builds only. The rules are
 * made up and simple (see [DemoRules]): the two sides take turns, but nothing stops a king from
 * being taken. A capture is marked as a correct move. With "Take moves back" on, every move is
 * marked as wrong and then taken back, the way a wrong puzzle move will be. The chips choose the
 * pieces: the SVG sets shipped with the app, or the phone's own chess symbols.
 */
@Composable
fun BoardDemoScreen(modifier: Modifier = Modifier, theme: BoardTheme = BoardTheme.Brown) {
    var position by remember { mutableStateOf(BoardPosition.Start) }
    var sideToMove by remember { mutableStateOf(PieceColor.White) }
    var lastMove by remember { mutableStateOf<BoardMove?>(null) }
    var correct by remember { mutableStateOf<Square?>(null) }
    var wrong by remember { mutableStateOf<Square?>(null) }
    var hint by remember { mutableStateOf<Square?>(null) }
    var busy by remember { mutableStateOf(false) }

    var flipped by rememberSaveable { mutableStateOf(false) }
    var coordinates by rememberSaveable { mutableStateOf(true) }
    var animate by rememberSaveable { mutableStateOf(true) }
    var takeBack by rememberSaveable { mutableStateOf(false) }

    // The piece sets on offer, read from the app's assets. Null picks the phone's chess symbols.
    val context = LocalContext.current
    var catalog by remember { mutableStateOf<PieceSetCatalog?>(null) }
    LaunchedEffect(context) { catalog = runCatching { PieceSetCatalog.load(context) }.getOrNull() }
    var pieceSetId by rememberSaveable { mutableStateOf<String?>(SvgPieceSet.Default.id) }

    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf<Job?>(null) }

    fun show(newPosition: BoardPosition, toMove: PieceColor) {
        running?.cancel()
        busy = false
        position = newPosition
        sideToMove = toMove
        lastMove = null
        correct = null
        wrong = null
        hint = null
    }

    fun onMove(move: BoardMove) {
        val before = position
        val lastMoveBefore = lastMove
        val captures = before[move.to] != null
        position = DemoRules.play(before, move)
        lastMove = move
        hint = null
        correct = null
        if (takeBack) {
            wrong = move.to
            busy = true
            running = scope.launch {
                delay(TAKE_BACK_MILLIS)
                position = before
                lastMove = lastMoveBefore
                wrong = null
                busy = false
            }
        } else {
            if (captures) correct = move.to
            sideToMove = sideToMove.opposite
        }
    }

    fun playScript() {
        show(BoardPosition.fromFen(Script.first().first), PieceColor.White)
        busy = true
        running = scope.launch {
            for ((fen, move) in Script.drop(1)) {
                delay(SCRIPT_STEP_MILLIS)
                position = BoardPosition.fromFen(fen)
                lastMove = move
            }
            busy = false
        }
    }

    val board: @Composable (Modifier) -> Unit = { boardModifier ->
        ChessBoard(
            position = position,
            modifier = boardModifier,
            bottomSide = if (flipped) PieceColor.Black else PieceColor.White,
            movableSide = if (busy) null else sideToMove,
            legalDestinations = { from -> DemoRules.destinations(position, from) },
            isPromotion = { from, to -> DemoRules.isPromotion(position, from, to) },
            onMove = ::onMove,
            highlights = BoardHighlights(
                lastMove = lastMove,
                check = DemoRules.attackedKing(position, sideToMove),
                hint = hint,
                wrongMove = wrong,
                correctMove = correct,
            ),
            showCoordinates = coordinates,
            animate = animate,
            pieceSet = pieceSetId?.let { SvgPieceSet(it) } ?: GlyphPieceSet,
            theme = theme,
        )
    }

    val controls: @Composable () -> Unit = {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleLarge,
        )
        val turn = when {
            busy -> "Board locked"
            sideToMove == PieceColor.White -> "White to move"
            else -> "Black to move"
        }
        Text(
            text = turn + (lastMove?.let { " · last move ${it.uci}" } ?: ""),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("demo-status"),
        )
        val choices = catalog?.sets.orEmpty().map { it.id to it.name } + (null to "System symbols")
        for (row in choices.chunked(3)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((id, name) in row) {
                    FilterChip(
                        selected = pieceSetId == id,
                        onClick = { pieceSetId = id },
                        label = { Text(name) },
                        modifier = Modifier.testTag("demo-pieces-${id ?: "glyphs"}"),
                    )
                }
            }
        }
        DemoSwitch("Flip board", flipped) { flipped = it }
        DemoSwitch("Coordinates", coordinates) { coordinates = it }
        DemoSwitch("Animations", animate) { animate = it }
        DemoSwitch("Take moves back (as wrong)", takeBack) { takeBack = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = ::playScript, modifier = Modifier.weight(1f)) { Text("Scripted moves") }
            OutlinedButton(
                onClick = { hint = DemoRules.hint(position, sideToMove) },
                enabled = !busy,
                modifier = Modifier.weight(1f),
            ) { Text("Hint") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { show(BoardPosition.Start, PieceColor.White) },
                modifier = Modifier.weight(1f),
            ) { Text("Start position") }
            OutlinedButton(
                onClick = { show(BoardPosition.fromFen(PROMOTION_FEN), PieceColor.White) },
                modifier = Modifier.weight(1f),
            ) { Text("Promotions") }
        }
    }

    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(innerPadding)) {
            if (maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize()) {
                    board(Modifier.fillMaxHeight())
                    Column(
                        modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) { controls() }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    board(Modifier.fillMaxWidth())
                    Column(
                        modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) { controls() }
                }
            }
        }
    }
}

@Composable
private fun DemoSwitch(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onCheckedChange, modifier = Modifier.testTag("demo-switch-$label"))
    }
}

/**
 * The demo's made-up rules: pieces move as in chess, but there is no check, no castling and no
 * en passant. Enough for the board to have legal and illegal squares, captures and promotions.
 */
private object DemoRules {

    fun destinations(position: BoardPosition, from: Square): Set<Square> {
        val piece = position[from] ?: return emptySet()
        val result = HashSet<Square>()

        fun offset(files: Int, ranks: Int): Square? {
            val file = from.file + files
            val rank = from.rank + ranks
            return if (file in 0..7 && rank in 0..7) Square(file, rank) else null
        }

        fun step(files: Int, ranks: Int) {
            val to = offset(files, ranks) ?: return
            if (position[to]?.color != piece.color) result += to
        }

        fun slide(files: Int, ranks: Int) {
            for (distance in 1..7) {
                val to = offset(files * distance, ranks * distance) ?: return
                val blocker = position[to]
                if (blocker?.color != piece.color) result += to
                if (blocker != null) return
            }
        }

        when (piece.type) {
            PieceType.Pawn -> {
                val forward = if (piece.color == PieceColor.White) 1 else -1
                val homeRank = if (piece.color == PieceColor.White) 1 else 6
                val one = offset(0, forward)
                if (one != null && position[one] == null) {
                    result += one
                    val two = offset(0, 2 * forward)
                    if (from.rank == homeRank && two != null && position[two] == null) result += two
                }
                for (side in intArrayOf(-1, 1)) {
                    val to = offset(side, forward) ?: continue
                    if (position[to]?.color == piece.color.opposite) result += to
                }
            }

            PieceType.Knight -> for ((files, ranks) in KnightJumps) step(files, ranks)
            PieceType.King -> for ((files, ranks) in Straight + Diagonal) step(files, ranks)
            PieceType.Rook -> for ((files, ranks) in Straight) slide(files, ranks)
            PieceType.Bishop -> for ((files, ranks) in Diagonal) slide(files, ranks)
            PieceType.Queen -> for ((files, ranks) in Straight + Diagonal) slide(files, ranks)
        }
        return result
    }

    fun isPromotion(position: BoardPosition, from: Square, to: Square): Boolean =
        position[from]?.type == PieceType.Pawn && (to.rank == 0 || to.rank == 7)

    fun play(position: BoardPosition, move: BoardMove): BoardPosition {
        val piece = position[move.from] ?: return position
        val arrives = move.promotion?.let { Piece(piece.color, it) } ?: piece
        return BoardPosition(position.pieces - move.from + (move.to to arrives))
    }

    /** The square of [side]'s king if a piece of the other side could take it, else null. */
    fun attackedKing(position: BoardPosition, side: PieceColor): Square? {
        val king = position.pieces.entries.firstOrNull { it.value == Piece(side, PieceType.King) }?.key ?: return null
        val attacked = position.pieces.any { (square, piece) ->
            piece.color != side && king in destinations(position, square)
        }
        return if (attacked) king else null
    }

    /** A piece of [side] worth pointing at: one that can capture, or failing that one that can move. */
    fun hint(position: BoardPosition, side: PieceColor): Square? {
        val movable = position.pieces.keys
            .filter { position[it]?.color == side }
            .sortedBy { it.index }
            .filter { destinations(position, it).isNotEmpty() }
        return movable.firstOrNull { from -> destinations(position, from).any { position[it] != null } }
            ?: movable.firstOrNull()
    }

    private val Straight = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
    private val Diagonal = listOf(1 to 1, 1 to -1, -1 to 1, -1 to -1)
    private val KnightJumps = listOf(1 to 2, 2 to 1, 2 to -1, 1 to -2, -1 to -2, -2 to -1, -2 to 1, -1 to 2)
}

/**
 * Positions shown one after another by "Scripted moves", as if an opponent were playing: castling
 * (the rook slides too), a pawn's double step, an en passant capture (the taken pawn is not on the
 * square the capturing pawn lands on), a promotion, a promotion with a capture, and that last move
 * taken back. The board is only ever given the positions, never the moves.
 */
private val Script: List<Pair<String, BoardMove?>> = listOf(
    "1n2k3/P2p4/8/4P3/8/8/2p5/4K2R" to null,
    "1n2k3/P2p4/8/4P3/8/8/2p5/5RK1" to BoardMove(Square("e1"), Square("g1")),
    "1n2k3/P7/8/3pP3/8/8/2p5/5RK1" to BoardMove(Square("d7"), Square("d5")),
    "1n2k3/P7/3P4/8/8/8/2p5/5RK1" to BoardMove(Square("e5"), Square("d6")),
    "1n2k3/P7/3P4/8/8/8/8/2q2RK1" to BoardMove(Square("c2"), Square("c1")),
    "1Q2k3/8/3P4/8/8/8/8/2q2RK1" to BoardMove(Square("a7"), Square("b8")),
    "1n2k3/P7/3P4/8/8/8/8/2q2RK1" to BoardMove(Square("c2"), Square("c1")),
)

private const val PROMOTION_FEN = "1n2k3/PPP5/8/8/8/8/ppp5/1N2K3"
private const val SCRIPT_STEP_MILLIS = 900L
private const val TAKE_BACK_MILLIS = 800L

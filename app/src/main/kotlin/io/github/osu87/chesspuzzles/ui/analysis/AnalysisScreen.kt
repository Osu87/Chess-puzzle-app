package io.github.osu87.chesspuzzles.ui.analysis

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.osu87.chesspuzzles.R
import io.github.osu87.chesspuzzles.core.chess.Color as ChessColor
import io.github.osu87.chesspuzzles.core.engine.Evaluation
import io.github.osu87.chesspuzzles.data.engine.EngineState
import io.github.osu87.chesspuzzles.data.settings.Settings
import io.github.osu87.chesspuzzles.ui.feedback.MoveFeedbackEffect
import io.github.osu87.chesspuzzles.ui.feedback.rememberArrowStartFeedback
import io.github.osu87.chesspuzzles.ui.settings.arrowStart
import io.github.osu87.chesspuzzles.data.settings.BoardPlacement
import io.github.osu87.chesspuzzles.ui.settings.arrangement
import io.github.osu87.chesspuzzles.ui.settings.boardTheme
import io.github.osu87.chesspuzzles.ui.settings.rememberSteadyHeight
import io.github.osu87.chesspuzzles.ui.settings.steadyHeight
import io.github.osu87.chesspuzzles.ui.settings.pieceSet
import io.github.osu87.chesspuzzles.ui.board.ChessBoard
import io.github.osu87.chesspuzzles.ui.board.PieceColor

/** Test tags of the analysis screen's parts. */
object AnalysisTestTags {
    const val Evaluation = "analysis-evaluation"
    const val Depth = "analysis-depth"
    const val BestLine = "analysis-best-line"
    const val Bar = "analysis-bar"
    const val EngineMessage = "analysis-engine-message"
    const val Retry = "analysis-retry"
    const val First = "analysis-first"
    const val Previous = "analysis-previous"
    const val Next = "analysis-next"
    const val Last = "analysis-last"
    const val BackToLine = "analysis-back-to-line"
    const val Flip = "analysis-flip"
    const val Back = "analysis-back"
    const val Layout = "analysis-layout"
    const val Panel = "analysis-panel"

    fun lineMove(index: Int) = "analysis-line-move-$index"
    fun sideMove(index: Int) = "analysis-side-move-$index"
}

/**
 * The analysis board of a finished puzzle: the board with an evaluation bar, the engine's
 * evaluation, depth and best line for the position shown, buttons to step through the puzzle's
 * line, and the moves of the puzzle's line and of the player's own side line.
 *
 * The engine runs only while this screen is started (visible): leaving it or sending the app to
 * the background quits the engine.
 *
 * @param onBack Leaves the screen; offered when the puzzle cannot be loaded.
 */
@Composable
fun AnalysisScreen(
    viewModel: AnalysisViewModel,
    settings: Settings,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    LifecycleStartEffect(viewModel) {
        viewModel.onScreenStarted()
        onStopOrDispose { viewModel.onScreenStopped() }
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    MoveFeedbackEffect(state.position, state.highlights.lastMove, settings.sounds, settings.vibration)

    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            when (state.status) {
                AnalysisStatus.LOADING -> Message(stringResource(R.string.analysis_loading), null)
                AnalysisStatus.FAILED -> Message(stringResource(R.string.analysis_failed), onBack)
                AnalysisStatus.READY -> Ready(state, viewModel, settings)
            }
        }
    }
}

@Composable
private fun Message(text: String, onBack: (() -> Unit)?) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium)
        if (onBack != null) {
            Button(onClick = onBack, modifier = Modifier.testTag(AnalysisTestTags.Back)) {
                Text(stringResource(R.string.analysis_back))
            }
        }
    }
}

@Composable
private fun Ready(state: AnalysisUiState, viewModel: AnalysisViewModel, settings: Settings) {
    val board: @Composable (Dp) -> Unit = { size ->
        BoardWithBar(state, viewModel, settings, size)
    }
    val panel: @Composable ColumnScope.() -> Unit = { Panel(state, viewModel) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = maxWidth
        val height = maxHeight
        if (width > height) {
            Row(Modifier.fillMaxSize()) {
                board(min(height, width * 0.55f))
                Column(
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = panel,
                )
            }
        } else {
            // The board and the panel, at the top, centre or bottom (Settings > Board). At the
            // top the panel fills the rest, as before; otherwise it takes only what it needs.
            val placement = settings.boardPlacement
            val steady = rememberSteadyHeight(placement)
            Column(
                Modifier.fillMaxSize().testTag(AnalysisTestTags.Layout),
                verticalArrangement = placement.arrangement(),
            ) {
                // Leave room for the evaluation and the buttons, even on a short screen.
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    board(min(width, height * 0.6f))
                }
                Column(
                    modifier = Modifier
                        .weight(1f, fill = placement == BoardPlacement.Top)
                        .steadyHeight(steady)
                        .testTag(AnalysisTestTags.Panel)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = panel,
                )
            }
        }
    }
}

private val BarWidth = 14.dp

/** The board, [size] wide in all, with the evaluation bar down its left side. */
@Composable
private fun BoardWithBar(state: AnalysisUiState, viewModel: AnalysisViewModel, settings: Settings, size: Dp) {
    val boardSize = size - BarWidth
    val arrowFeedback = rememberArrowStartFeedback(settings.vibration)
    Row(Modifier.size(width = size, height = boardSize)) {
        EvaluationBar(state.engine, state.bottomSide, Modifier.width(BarWidth).fillMaxHeight())
        // A new puzzle or a refused move is a new board: its pieces appear rather than slide.
        key(state.boardKey) {
            ChessBoard(
                position = state.position,
                modifier = Modifier.size(boardSize),
                bottomSide = state.bottomSide,
                movableSide = state.movableSide,
                legalDestinations = viewModel::legalDestinations,
                isPromotion = viewModel::isPromotion,
                onMove = viewModel::onMove,
                highlights = state.highlights,
                showCoordinates = settings.showCoordinates,
                animate = settings.animatePieces,
                pieceSet = settings.pieceSet(),
                theme = settings.boardTheme(),
                arrowStart = settings.arrowStart(),
                onArrowStart = arrowFeedback,
            )
        }
    }
}

/**
 * White's share of the evaluation, from White's end of the board. Keeps the last value while the
 * engine thinks about a new position, so it does not jump to the middle and back.
 */
@Composable
private fun EvaluationBar(engine: EngineView, bottomSide: PieceColor, modifier: Modifier) {
    val evaluation = when (engine) {
        is EngineView.Result -> engine.evaluation
        is EngineView.GameOver -> engine.result
        else -> null
    }
    var last by remember { mutableFloatStateOf(0.5f) }
    if (evaluation != null) last = evaluation.bar.toFloat()
    val white by animateFloatAsState(last, label = "evaluation bar")
    val description = evaluation?.let { stringResource(R.string.analysis_bar_description, evaluationText(it)) }
    val light = Color(0xFFF2F2F2)
    val dark = Color(0xFF3A3A3A)
    Column(
        modifier
            .border(1.dp, MaterialTheme.colorScheme.outline)
            .testTag(AnalysisTestTags.Bar)
            .semantics { if (description != null) contentDescription = description },
    ) {
        // White's part is at White's end: the bottom, unless the board is turned round.
        val whiteAtBottom = bottomSide == PieceColor.White
        val top = if (whiteAtBottom) 1f - white else white
        if (top > 0f) Box(Modifier.fillMaxWidth().weight(top).background(if (whiteAtBottom) dark else light))
        if (top < 1f) Box(Modifier.fillMaxWidth().weight(1f - top).background(if (whiteAtBottom) light else dark))
    }
}

@Composable
private fun ColumnScope.Panel(state: AnalysisUiState, viewModel: AnalysisViewModel) {
    EngineSummary(state.engine, viewModel::retry)

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        StepButton("«", R.string.analysis_first, AnalysisTestTags.First, state.canGoBack, viewModel::first)
        StepButton("‹", R.string.analysis_previous, AnalysisTestTags.Previous, state.canGoBack, viewModel::back)
        StepButton("›", R.string.analysis_next, AnalysisTestTags.Next, state.canGoForward, viewModel::forward)
        StepButton("»", R.string.analysis_last, AnalysisTestTags.Last, state.canGoForward, viewModel::last)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = viewModel::flip,
            modifier = Modifier.weight(1f).testTag(AnalysisTestTags.Flip),
        ) { Text(stringResource(R.string.analysis_flip)) }
        OutlinedButton(
            onClick = viewModel::backToLine,
            enabled = state.hasSideLine,
            modifier = Modifier.weight(1f).testTag(AnalysisTestTags.BackToLine),
        ) { Text(stringResource(R.string.analysis_back_to_line)) }
    }

    MoveList(stringResource(R.string.analysis_puzzle_line), state.lineMoves, AnalysisTestTags::lineMove, viewModel::goTo)
    if (state.hasSideLine) {
        MoveList(stringResource(R.string.analysis_your_line), state.sideMoves, AnalysisTestTags::sideMove, viewModel::goTo)
    } else {
        Text(
            stringResource(R.string.analysis_try_moves),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.StepButton(
    symbol: String,
    description: Int,
    tag: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val label = stringResource(description)
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.weight(1f).testTag(tag).semantics { contentDescription = label },
    ) {
        Text(symbol, style = MaterialTheme.typography.titleLarge)
    }
}

/** The evaluation and depth, the best line, or what the engine is doing instead. */
@Composable
private fun EngineSummary(engine: EngineView, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 72.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        when (engine) {
            is EngineView.Result -> {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        evaluationText(engine.evaluation),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.testTag(AnalysisTestTags.Evaluation),
                    )
                    Text(
                        stringResource(
                            if (engine.searching) R.string.analysis_depth_searching else R.string.analysis_depth,
                            engine.depth,
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag(AnalysisTestTags.Depth),
                    )
                }
                if (engine.bestLine.isNotEmpty()) {
                    Text(
                        stringResource(R.string.analysis_best_line, engine.bestLine),
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 3,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.testTag(AnalysisTestTags.BestLine),
                    )
                }
            }
            is EngineView.GameOver -> Text(
                evaluationText(engine.result),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.testTag(AnalysisTestTags.Evaluation),
            )
            EngineView.Thinking, EngineView.Off -> Text(
                stringResource(if (engine == EngineView.Off) R.string.analysis_engine_off else R.string.analysis_engine_starting),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(AnalysisTestTags.EngineMessage),
            )
            is EngineView.Failed -> {
                Text(
                    stringResource(
                        when (engine.reason) {
                            EngineState.FailReason.CANNOT_START -> R.string.analysis_engine_cannot_start
                            EngineState.FailReason.STOPPED_UNEXPECTEDLY -> R.string.analysis_engine_stopped
                        },
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .testTag(AnalysisTestTags.EngineMessage)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
                Button(onClick = onRetry, modifier = Modifier.testTag(AnalysisTestTags.Retry)) {
                    Text(stringResource(R.string.analysis_retry))
                }
            }
        }
    }
}

/** A heading and the moves under it; tapping a move goes there. */
@Composable
private fun MoveList(
    title: String,
    moves: List<MoveLabel>,
    tagOf: (Int) -> String,
    onGo: (AnalysisCursor) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            moves.forEachIndexed { index, move ->
                val colors = MaterialTheme.colorScheme
                Text(
                    text = move.label,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (move.isCurrent) FontWeight.Bold else FontWeight.Normal,
                    color = if (move.isCurrent) colors.onPrimaryContainer else colors.onSurface,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (move.isCurrent) colors.primaryContainer else Color.Transparent)
                        .clickable(role = Role.Button) { onGo(move.cursor) }
                        .semantics { selected = move.isCurrent }
                        .heightIn(min = 40.dp)
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                        .testTag(tagOf(index)),
                )
            }
        }
    }
}

/** [evaluation] in words: `+1.2`, "Mate in 3 for White", "Checkmate: Black wins". */
@Composable
fun evaluationText(evaluation: Evaluation): String = when (evaluation) {
    is Evaluation.Centipawns -> evaluation.text
    is Evaluation.MateIn -> if (evaluation.moves > 0) {
        pluralStringResource(R.plurals.analysis_mate_white, evaluation.moves, evaluation.moves)
    } else {
        pluralStringResource(R.plurals.analysis_mate_black, -evaluation.moves, -evaluation.moves)
    }
    is Evaluation.Checkmate -> stringResource(
        if (evaluation.winner == ChessColor.WHITE) R.string.analysis_checkmate_white else R.string.analysis_checkmate_black,
    )
    Evaluation.Stalemate -> stringResource(R.string.analysis_stalemate)
}

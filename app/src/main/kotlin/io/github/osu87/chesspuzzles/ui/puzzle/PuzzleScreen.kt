package io.github.osu87.chesspuzzles.ui.puzzle

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.annotation.StringRes
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.osu87.chesspuzzles.R
import io.github.osu87.chesspuzzles.core.model.PuzzleResult
import io.github.osu87.chesspuzzles.ui.RatingText
import io.github.osu87.chesspuzzles.data.settings.Settings
import io.github.osu87.chesspuzzles.ui.feedback.MoveFeedbackEffect
import io.github.osu87.chesspuzzles.ui.feedback.rememberArrowStartFeedback
import io.github.osu87.chesspuzzles.ui.settings.arrowStart
import io.github.osu87.chesspuzzles.ui.settings.arrangement
import io.github.osu87.chesspuzzles.ui.settings.boardTheme
import io.github.osu87.chesspuzzles.ui.settings.rememberSteadyHeight
import io.github.osu87.chesspuzzles.ui.settings.steadyHeight
import io.github.osu87.chesspuzzles.ui.settings.pieceSet
import io.github.osu87.chesspuzzles.ui.board.ChessBoard
import io.github.osu87.chesspuzzles.ui.board.PieceColor

/** Test tags of the puzzle screen's parts. */
object PuzzleTestTags {
    const val Status = "puzzle-status"
    const val Rating = "puzzle-rating"
    const val PlayerRating = "puzzle-player-rating"
    const val Layout = "puzzle-layout"
    const val Controls = "puzzle-controls"
    const val RatingChange = "puzzle-rating-change"
    const val Hint = "puzzle-hint"
    const val Solution = "puzzle-solution"
    const val Flip = "puzzle-flip"
    const val Next = "puzzle-next"
    const val Previous = "puzzle-previous"
    const val EarlierResult = "puzzle-earlier-result"
    const val StepFirst = "puzzle-step-first"
    const val StepBack = "puzzle-step-back"
    const val StepForward = "puzzle-step-forward"
    const val StepLast = "puzzle-step-last"
    const val Mode = "puzzle-mode"
    const val Themes = "puzzle-themes"
    const val Opening = "puzzle-opening"
    const val Back = "puzzle-back"
    const val Analyse = "puzzle-analyse"
}

/**
 * The puzzle screen: what is being practised (unless it is normal rated play), the board, the
 * player's rating (written as on Home), a line of text saying what is going on, and the buttons.
 * Once a result is known a line under the status gives it with the rating change; the rating line
 * above already shows the new rating, so that line doesn't repeat it.
 *
 * "Previous puzzle" opens the puzzles done before, as they ended, with buttons to step through
 * their moves; "Next puzzle" comes forward again (see [PuzzleViewModel.previousPuzzle]).
 *
 * @param mode Which puzzles these are; it should match the view model's supplier and origin.
 * @param onBack Leaves the screen; offered when no puzzle is left. Null to offer nothing.
 * @param onAnalyse Opens the analysis board for the finished puzzle with this id; offered once the
 *   puzzle is finished. Null to offer nothing.
 */
@Composable
fun PuzzleScreen(
    viewModel: PuzzleViewModel,
    settings: Settings,
    modifier: Modifier = Modifier,
    mode: PuzzleMode = PuzzleMode.Rated,
    onBack: (() -> Unit)? = null,
    onAnalyse: ((puzzleId: String) -> Unit)? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    MoveFeedbackEffect(state.position, state.highlights.lastMove, settings.sounds, settings.vibration)
    val arrowFeedback = rememberArrowStartFeedback(settings.vibration)

    val board: @Composable (Modifier) -> Unit = { boardModifier ->
        // A new puzzle is a new board: its pieces appear rather than slide there.
        key(state.boardKey) {
            ChessBoard(
                position = state.position,
                modifier = boardModifier,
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

    val controls: @Composable ColumnScope.() -> Unit = {
        PlayerRatingLine(state)
        StatusText(state, mode)
        if (state.status == PuzzleStatus.NO_PUZZLES && onBack != null) {
            Button(onClick = onBack, modifier = Modifier.fillMaxWidth().testTag(PuzzleTestTags.Back)) {
                Text(
                    stringResource(
                        when (mode) {
                            is PuzzleMode.Practice -> R.string.puzzle_back_to_practice
                            PuzzleMode.Review -> R.string.puzzle_back_to_review
                            PuzzleMode.Rated -> R.string.puzzle_back_home
                        },
                    ),
                )
            }
        }
        val lookBack = state.lookBack
        if (lookBack != null) {
            MoveSteps(lookBack, viewModel::showMove)
        } else if (!state.isOver && state.status != PuzzleStatus.NO_PUZZLES) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = viewModel::hint,
                    enabled = state.canHint,
                    modifier = Modifier.weight(1f).testTag(PuzzleTestTags.Hint),
                ) { Text(stringResource(R.string.puzzle_hint_button)) }
                OutlinedButton(
                    onClick = viewModel::showSolution,
                    enabled = state.canShowSolution,
                    modifier = Modifier.weight(1f).testTag(PuzzleTestTags.Solution),
                ) { Text(stringResource(R.string.puzzle_solution_button)) }
            }
        }
        val finishedId = state.finishedPuzzleId
        if ((state.isOver || lookBack != null) && finishedId != null && onAnalyse != null) {
            OutlinedButton(
                onClick = { onAnalyse(finishedId) },
                modifier = Modifier.fillMaxWidth().testTag(PuzzleTestTags.Analyse),
            ) { Text(stringResource(R.string.puzzle_analyse)) }
        }
        // With no puzzle left there is nothing to flip or skip: only the way back above.
        if (state.status != PuzzleStatus.NO_PUZZLES || onBack == null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            // Three to a row: a little less padding, so each label fits on one line.
            OutlinedButton(
                onClick = viewModel::previousPuzzle,
                enabled = state.canGoToPrevious,
                contentPadding = CompactButtonPadding,
                modifier = Modifier.weight(1f).testTag(PuzzleTestTags.Previous),
            ) { Text(stringResource(R.string.puzzle_previous), textAlign = TextAlign.Center) }
            OutlinedButton(
                onClick = viewModel::flip,
                contentPadding = CompactButtonPadding,
                modifier = Modifier.weight(1f).testTag(PuzzleTestTags.Flip),
            ) { Text(stringResource(R.string.puzzle_flip), textAlign = TextAlign.Center) }
            val next: @Composable () -> Unit = { Text(stringResource(R.string.puzzle_next), textAlign = TextAlign.Center) }
            val nextModifier = Modifier.weight(1f).testTag(PuzzleTestTags.Next)
            val canLoad = state.status != PuzzleStatus.LOADING && state.status != PuzzleStatus.NO_PUZZLES
            if (state.isOver) {
                Button(onClick = viewModel::nextPuzzle, contentPadding = CompactButtonPadding, modifier = nextModifier, content = { next() })
            } else {
                OutlinedButton(
                    onClick = viewModel::nextPuzzle,
                    enabled = canLoad,
                    contentPadding = CompactButtonPadding,
                    modifier = nextModifier,
                    content = { next() },
                )
            }
        }
    }

    Scaffold(modifier = modifier.fillMaxSize()) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            ModeLine(mode)
            BoxWithConstraints(Modifier.fillMaxSize()) {
                if (maxWidth > maxHeight) {
                    Row(Modifier.fillMaxSize()) {
                        board(Modifier.fillMaxHeight())
                        Column(
                            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            content = controls,
                        )
                    }
                } else {
                    // The board and its buttons, at the top, centre or bottom (Settings > Board).
                    val placement = settings.boardPlacement
                    val steady = rememberSteadyHeight(placement)
                    Column(
                        Modifier.fillMaxSize().testTag(PuzzleTestTags.Layout),
                        verticalArrangement = placement.arrangement(),
                    ) {
                        Box(Modifier.weight(1f, fill = false).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            board(Modifier.fillMaxWidth())
                        }
                        Column(
                            modifier = Modifier
                                .steadyHeight(steady)
                                .testTag(PuzzleTestTags.Controls)
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            content = controls,
                        )
                    }
                }
            }
        }
    }
}

private val CompactButtonPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)

/** Buttons to step through an earlier puzzle's moves: first, back, forward, last. */
@Composable
private fun MoveSteps(view: LookBackView, onShow: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        StepButton("«", R.string.analysis_first, PuzzleTestTags.StepFirst, view.canStepBack) { onShow(0) }
        StepButton("‹", R.string.analysis_previous, PuzzleTestTags.StepBack, view.canStepBack) { onShow(view.moveIndex - 1) }
        StepButton("›", R.string.analysis_next, PuzzleTestTags.StepForward, view.canStepForward) { onShow(view.moveIndex + 1) }
        StepButton("»", R.string.analysis_last, PuzzleTestTags.StepLast, view.canStepForward) { onShow(view.moveCount) }
    }
}

@Composable
private fun RowScope.StepButton(symbol: String, @StringRes description: Int, tag: String, enabled: Boolean, onClick: () -> Unit) {
    val label = stringResource(description)
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.weight(1f).testTag(tag).semantics { contentDescription = label },
    ) { Text(symbol, style = MaterialTheme.typography.titleLarge) }
}

/** What is being practised, above the board. Nothing for normal rated play. */
@Composable
private fun ModeLine(mode: PuzzleMode) {
    val text = when (mode) {
        PuzzleMode.Rated -> return
        is PuzzleMode.Practice -> stringResource(R.string.puzzle_mode_practice, mode.label)
        PuzzleMode.Review -> stringResource(R.string.puzzle_mode_review)
    }
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag(PuzzleTestTags.Mode),
    )
}

/**
 * "Your rating: 1523", or "1523?" while provisional, as on Home. Blank (but there, so nothing below
 * moves) until the rating has been read.
 */
@Composable
private fun PlayerRatingLine(state: PuzzleUiState) {
    val rating = state.playerRating
    Text(
        text = if (rating == null) "" else stringResource(R.string.puzzle_player_rating, RatingText.of(rating)),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag(PuzzleTestTags.PlayerRating),
    )
}

@Composable
private fun StatusText(state: PuzzleUiState, mode: PuzzleMode) {
    val side = stringResource(if (state.solverSide == PieceColor.White) R.string.side_white else R.string.side_black)
    val text = when (state.status) {
        PuzzleStatus.LOADING -> stringResource(R.string.puzzle_loading)
        PuzzleStatus.OPPONENT_FIRST -> stringResource(R.string.puzzle_you_play, side)
        PuzzleStatus.YOUR_TURN -> stringResource(R.string.puzzle_your_turn, side)
        PuzzleStatus.CORRECT -> stringResource(R.string.puzzle_correct)
        PuzzleStatus.WRONG -> stringResource(R.string.puzzle_wrong)
        PuzzleStatus.SOLVED -> stringResource(R.string.puzzle_solved)
        PuzzleStatus.HINT -> stringResource(R.string.puzzle_hint)
        PuzzleStatus.SHOWING_SOLUTION -> stringResource(R.string.puzzle_showing_solution)
        PuzzleStatus.SOLUTION_SHOWN -> stringResource(R.string.puzzle_solution_shown)
        PuzzleStatus.NO_PUZZLES -> when (mode) {
            PuzzleMode.Rated -> stringResource(R.string.puzzle_none_left)
            is PuzzleMode.Practice -> stringResource(R.string.puzzle_none_left_practice, mode.label)
            PuzzleMode.Review -> stringResource(R.string.puzzle_none_left_review)
        }
        PuzzleStatus.FAILED -> stringResource(R.string.puzzle_failed)
        PuzzleStatus.LOOKING_BACK -> stringResource(R.string.puzzle_looking_back)
    }
    val color = when (state.status) {
        PuzzleStatus.WRONG, PuzzleStatus.FAILED, PuzzleStatus.SOLUTION_SHOWN -> MaterialTheme.colorScheme.error
        PuzzleStatus.CORRECT, PuzzleStatus.SOLVED -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    Column(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = color,
            modifier = Modifier
                .testTag(PuzzleTestTags.Status)
                .semantics { liveRegion = LiveRegionMode.Polite },
        )
        val change = state.ratingChange
        val result = state.result
        val earlier = state.lookBack?.attempt
        if (earlier != null) {
            // As it was stored then: no rating change is shown, since nothing changes now.
            Text(
                text = stringResource(
                    R.string.puzzle_earlier_result,
                    stringResource(
                        when {
                            earlier.result == PuzzleResult.WIN -> R.string.puzzle_result_win
                            earlier.result == PuzzleResult.DRAW -> R.string.puzzle_result_draw
                            earlier.solutionShown -> R.string.puzzle_result_loss_solution
                            else -> R.string.puzzle_result_loss
                        },
                    ),
                ),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.testTag(PuzzleTestTags.EarlierResult),
            )
        }
        if (change != null && result != null) {
            val resultText = stringResource(
                when (result) {
                    PuzzleResult.WIN -> R.string.puzzle_result_win
                    PuzzleResult.DRAW -> R.string.puzzle_result_draw
                    PuzzleResult.LOSS -> R.string.puzzle_result_loss
                },
            )
            Text(
                // The new rating itself is on the rating line above.
                text = if (mode == PuzzleMode.Review) {
                    // Review puzzles don't change the rating: say so instead of showing a change.
                    stringResource(R.string.puzzle_review_result, resultText)
                } else {
                    stringResource(R.string.puzzle_rating_change, resultText, RatingText.change(change.before, change.after))
                },
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.testTag(PuzzleTestTags.RatingChange),
            )
        }
        val rating = state.puzzleRating
        if (rating != null) {
            Text(
                text = stringResource(R.string.puzzle_rating, rating),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(PuzzleTestTags.Rating),
            )
        }
        if (state.themes.isNotEmpty()) {
            Text(
                text = stringResource(R.string.puzzle_themes, PuzzleTagsText.themes(state.themes).joinToString(", ")),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(PuzzleTestTags.Themes),
            )
        }
        val opening = PuzzleTagsText.opening(state.openingTags)
        if (opening != null) {
            Text(
                text = stringResource(R.string.puzzle_opening, opening),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(PuzzleTestTags.Opening),
            )
        }
    }
}

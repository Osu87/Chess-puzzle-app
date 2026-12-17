package io.github.osu87.chesspuzzles.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import io.github.osu87.chesspuzzles.data.settings.ArrowGesture
import io.github.osu87.chesspuzzles.data.settings.BoardPlacement
import io.github.osu87.chesspuzzles.data.settings.Settings
import io.github.osu87.chesspuzzles.ui.board.ArrowStart
import io.github.osu87.chesspuzzles.ui.board.BoardTheme
import io.github.osu87.chesspuzzles.ui.board.BoardThemes
import io.github.osu87.chesspuzzles.ui.board.PieceSet
import io.github.osu87.chesspuzzles.ui.board.SvgPieceSet

/*
 * What every board in the app takes from the settings. Pass both to each ChessBoard, so that all
 * of them (puzzle, analysis, the preview in Settings) look the same and change together.
 */

/** The board theme the player chose. */
fun Settings.boardTheme(): BoardTheme = BoardThemes.byId(boardThemeId)

/** The piece set the player chose. */
fun Settings.pieceSet(): PieceSet = SvgPieceSet(pieceSetId)

/** What starts an arrow on the puzzle and analysis boards: pass it to `ChessBoard` as `arrowStart`. */
fun Settings.arrowStart(): ArrowStart = when (arrowGesture) {
    ArrowGesture.Hold -> ArrowStart.Hold
    ArrowGesture.DoubleTap -> ArrowStart.DoubleTap
    ArrowGesture.Both -> ArrowStart.Both
}

/*
 * Where the board goes (Settings > Board > Board position). The puzzle and analysis screens use
 * these in portrait only: a column of the board and its buttons, arranged by the setting, with the
 * part under the board held steady. In landscape, or when the content is taller than the screen,
 * there is no room to spare and the setting changes nothing.
 */

/** The column's arrangement for the player's board position. */
fun BoardPlacement.arrangement(): Arrangement.Vertical = when (this) {
    BoardPlacement.Top -> Arrangement.Top
    BoardPlacement.Centre -> Arrangement.Center
    BoardPlacement.Bottom -> Arrangement.Bottom
}

/**
 * The tallest the part under the board has been, for [steadyHeight]. Not drawing state: it is read
 * and written only while measuring.
 */
class SteadyHeight internal constructor() {
    internal var tallest = 0
}

/** A [SteadyHeight] for this screen, or null at the top, where none is needed. */
@Composable
fun rememberSteadyHeight(placement: BoardPlacement): SteadyHeight? {
    val steady = remember(placement) { SteadyHeight() }
    return if (placement == BoardPlacement.Top) null else steady
}

/**
 * For the part under the board, unless the board is at the top ([steady] null): it never gets
 * shorter while the screen is shown, only taller, so the board doesn't move each time a line of
 * text or a button comes and goes (it moves only when that part is taller than it has been yet).
 * At the top the part below grows downwards and the board never moves, so nothing is done there.
 */
fun Modifier.steadyHeight(steady: SteadyHeight?): Modifier =
    if (steady == null) {
        this
    } else {
        layout { measurable, constraints ->
            val floor = steady.tallest.coerceIn(constraints.minHeight, constraints.maxHeight)
            val placeable = measurable.measure(constraints.copy(minHeight = floor))
            if (placeable.height > steady.tallest) steady.tallest = placeable.height
            layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
        }
    }

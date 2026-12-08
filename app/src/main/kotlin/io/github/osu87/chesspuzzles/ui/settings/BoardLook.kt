package io.github.osu87.chesspuzzles.ui.settings

import io.github.osu87.chesspuzzles.data.settings.Settings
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

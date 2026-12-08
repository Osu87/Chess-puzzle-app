package io.github.osu87.chesspuzzles.ui.board

import kotlin.math.roundToInt

/*
 * Where squares are on the screen. Columns count from the left and rows from the top, both 0..7,
 * whichever side is at the bottom. Plain Kotlin, so it is tested on the JVM.
 */

/** The column [this] square is drawn in, counted from the left. */
internal fun Square.column(bottomSide: PieceColor): Int = if (bottomSide == PieceColor.White) file else 7 - file

/** The row [this] square is drawn in, counted from the top. */
internal fun Square.row(bottomSide: PieceColor): Int = if (bottomSide == PieceColor.White) 7 - rank else rank

/** The square drawn in [column] (from the left) and [row] (from the top). */
internal fun squareAt(column: Int, row: Int, bottomSide: PieceColor): Square =
    if (bottomSide == PieceColor.White) Square(column, 7 - row) else Square(7 - column, row)

/**
 * The square under the point ([x], [y]), measured in pixels from the top-left corner of a board
 * [boardSide] pixels wide. Null if the point is off the board.
 */
internal fun squareAtPoint(x: Float, y: Float, boardSide: Float, bottomSide: PieceColor): Square? {
    if (boardSide <= 0f || x < 0f || y < 0f || x >= boardSide || y >= boardSide) return null
    val column = (x * 8f / boardSide).toInt().coerceIn(0, 7)
    val row = (y * 8f / boardSide).toInt().coerceIn(0, 7)
    return squareAt(column, row, bottomSide)
}

/**
 * Turns a file into a column, or a column into a file: the same sum both ways. Fractions are
 * allowed, for a piece that is between squares.
 */
internal fun flipFile(file: Float, bottomSide: PieceColor): Float = if (bottomSide == PieceColor.White) file else 7f - file

/** Turns a rank into a row, or a row into a rank. Fractions are allowed. */
internal fun flipRank(rank: Float, bottomSide: PieceColor): Float = if (bottomSide == PieceColor.White) 7f - rank else rank

/** The file letters under the board, from left to right. */
internal fun fileLabels(bottomSide: PieceColor): List<String> =
    List(8) { column -> ('a' + squareAt(column, 7, bottomSide).file).toString() }

/** The rank numbers beside the board, from top to bottom. */
internal fun rankLabels(bottomSide: PieceColor): List<String> =
    List(8) { row -> (squareAt(0, row, bottomSide).rank + 1).toString() }

/** True if the square in [column] and [row] is a dark one. The top-left square is always light. */
internal fun isDarkCell(column: Int, row: Int): Boolean = (column + row) % 2 == 1

/**
 * The pixel where column or row [index] (0..8) starts on a board [boardSide] pixels wide, rounded
 * to a whole pixel so that neighbouring squares meet without a seam.
 */
internal fun cellEdge(index: Int, boardSide: Float): Float = (index * boardSide / 8f).roundToInt().toFloat()

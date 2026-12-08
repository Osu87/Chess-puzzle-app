package io.github.osu87.chesspuzzles.ui.settings

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import io.github.osu87.chesspuzzles.ui.board.BoardTestTags
import io.github.osu87.chesspuzzles.ui.board.Square
import kotlin.math.abs
import kotlin.math.roundToInt

/** Reads the pixels of the one board on screen, square by square. */
internal class BoardPixels(private val rule: ComposeTestRule) {

    private fun board(): Bitmap =
        rule.onNodeWithTag(BoardTestTags.Board).captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)

    private fun squareBox(name: String): IntArray {
        val board = rule.onNodeWithTag(BoardTestTags.Board).fetchSemanticsNode().boundsInRoot
        val square = rule.onNodeWithTag(BoardTestTags.square(Square(name))).fetchSemanticsNode().boundsInRoot
        return intArrayOf(
            (square.left - board.left).roundToInt(),
            (square.top - board.top).roundToInt(),
            square.width.roundToInt(),
            square.height.roundToInt(),
        )
    }

    /** The colour in the middle of square [name], where no coordinate or highlight mark is drawn. */
    fun middleOf(name: String): Color {
        val (left, top, width, height) = squareBox(name).toList()
        return Color(board().getPixel(left + width / 2, top + height / 2))
    }

    /** Every pixel of square [name], inset a little so that a neighbour's edge never counts. */
    fun square(name: String): IntArray {
        val (left, top, width, height) = squareBox(name).toList()
        val inset = width / 10
        val bitmap = board()
        val w = width - 2 * inset
        val h = height - 2 * inset
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, left + inset, top + inset, w, h)
        return pixels
    }
}

/** Whether two colours are the same but for rounding. */
internal fun Color.near(other: Color, tolerance: Float = 3f / 255f): Boolean =
    abs(red - other.red) <= tolerance && abs(green - other.green) <= tolerance && abs(blue - other.blue) <= tolerance

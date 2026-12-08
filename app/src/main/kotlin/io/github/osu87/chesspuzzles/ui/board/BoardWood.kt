package io.github.osu87.chesspuzzles.ui.board

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Paints the squares of a board [cells] squares wide, [side] pixels square, the way [theme] says:
 * flat colours, or for [BoardTexture.Wood] a plank of maple or walnut in each square, every one
 * with its own shade and grain. The grain is made up here from a fixed seed, so a board looks the
 * same every time; nothing is read from a file. Build one per size (in `drawWithCache`) and
 * [draw] it as often as needed.
 */
internal class BoardSquaresPainter(private val theme: BoardTheme, private val side: Float, private val cells: Int = 8) {

    private val planks: List<Plank> = if (theme.texture == BoardTexture.Wood) buildPlanks() else emptyList()

    /** One square of wood: its base shading and its grain lines, grouped by how they are stroked. */
    private class Plank(val rect: Rect, val shading: Brush)

    private class GrainGroup(val path: Path, val color: Color, val width: Float)

    private val grain: List<GrainGroup> = if (theme.texture == BoardTexture.Wood) buildGrain() else emptyList()

    fun DrawScope.draw() {
        when (theme.texture) {
            BoardTexture.Flat -> {
                drawRect(theme.lightSquare)
                for (row in 0 until cells) {
                    for (column in 0 until cells) {
                        if (isDarkCell(column, row)) {
                            val rect = rect(column, row)
                            drawRect(theme.darkSquare, rect.topLeft, rect.size)
                        }
                    }
                }
            }

            BoardTexture.Wood -> {
                for (plank in planks) drawRect(plank.shading, plank.rect.topLeft, plank.rect.size)
                for (group in grain) {
                    drawPath(group.path, group.color, style = Stroke(group.width, cap = StrokeCap.Butt))
                }
            }
        }
    }

    private fun edge(index: Int): Float = (index * side / cells).roundToInt().toFloat()

    private fun rect(column: Int, row: Int) = Rect(edge(column), edge(row), edge(column + 1), edge(row + 1))

    private fun random(column: Int, row: Int) = Random(SEED + column * 131 + row * 17 + cells * 7)

    private fun buildPlanks(): List<Plank> = buildList {
        for (row in 0 until cells) {
            for (column in 0 until cells) {
                val dark = isDarkCell(column, row)
                val base = if (dark) theme.darkSquare else theme.lightSquare
                val random = random(column, row)
                // Each plank a little lighter or darker than the next, and shaded along its grain.
                val shade = (random.nextFloat() - 0.5f) * 0.10f
                val middle = shift(base, shade)
                val rect = rect(column, row)
                val brush = Brush.linearGradient(
                    0f to shift(middle, 0.05f),
                    0.55f to middle,
                    1f to shift(middle, -0.06f),
                    start = Offset(rect.left, rect.top + rect.height * random.nextFloat()),
                    end = Offset(rect.right, rect.top + rect.height * random.nextFloat()),
                )
                add(Plank(rect, brush))
            }
        }
    }

    private fun buildGrain(): List<GrainGroup> {
        val cell = side / cells
        // Three strokes for each wood: fine dark lines, broad faint bands, and a light sheen.
        class Group(val color: Color, val width: Float) { val path = Path() }
        fun groupsFor(base: Color) = listOf(
            Group(shift(base, -0.34f).copy(alpha = 0.30f), cell * 0.010f),
            Group(shift(base, -0.24f).copy(alpha = 0.16f), cell * 0.040f),
            Group(shift(base, 0.22f).copy(alpha = 0.16f), cell * 0.022f),
        )
        val light = groupsFor(theme.lightSquare)
        val dark = groupsFor(theme.darkSquare)

        for (row in 0 until cells) {
            for (column in 0 until cells) {
                val groups = if (isDarkCell(column, row)) dark else light
                val rect = rect(column, row)
                val random = random(column, row)
                // Skip the three numbers the plank's shading took from the same seed.
                repeat(3) { random.nextFloat() }
                val lines = 8 + random.nextInt(4)
                // The whole plank's grain sways together, as a real board's does.
                val wavelength = rect.width * (0.8f + random.nextFloat() * 0.9f)
                val sway = rect.height * (0.015f + random.nextFloat() * 0.03f)
                val phase = random.nextFloat() * 2f * PI.toFloat()
                for (line in 0 until lines) {
                    val group = when {
                        line % 4 == 1 -> groups[1]
                        line % 5 == 3 -> groups[2]
                        else -> groups[0]
                    }
                    val margin = group.width / 2f + sway + rect.height * 0.01f
                    val y = rect.top + rect.height * (line + 0.3f + random.nextFloat() * 0.4f) / lines
                    val baseY = y.coerceIn(rect.top + margin, rect.bottom - margin)
                    val wobble = rect.height * random.nextFloat() * 0.008f
                    val ownPhase = phase + line * 0.35f
                    val steps = 16
                    for (step in 0..steps) {
                        val t = step / steps.toFloat()
                        val x = rect.left + rect.width * t
                        val angle = 2f * PI.toFloat() * (x - rect.left) / wavelength + ownPhase
                        val dy = sway * sin(angle) + wobble * sin(angle * 3.1f)
                        if (step == 0) group.path.moveTo(x, baseY + dy) else group.path.lineTo(x, baseY + dy)
                    }
                }
            }
        }
        return (light + dark).map { GrainGroup(it.path, it.color, it.width) }
    }

    private companion object {
        const val SEED = 20261208

        /** [color] made lighter (towards white) for a positive [amount], darker for a negative one. */
        fun shift(color: Color, amount: Float): Color =
            if (amount >= 0f) lerp(color, Color.White, amount) else lerp(color, Color.Black, -amount)
    }
}

/**
 * A small sample of [theme]: a corner of the board, [cells] squares wide, painted as the board
 * paints them. For pickers.
 */
@Composable
fun BoardThemeSwatch(theme: BoardTheme, modifier: Modifier = Modifier, cells: Int = 4) {
    Spacer(
        modifier.drawWithCache {
            val painter = BoardSquaresPainter(theme, size.minDimension, cells)
            onDrawBehind { with(painter) { draw() } }
        },
    )
}

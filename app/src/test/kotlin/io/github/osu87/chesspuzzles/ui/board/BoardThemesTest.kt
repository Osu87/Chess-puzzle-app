package io.github.osu87.chesspuzzles.ui.board

import androidx.compose.ui.graphics.Color
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The board themes on offer, and that each one's highlights and coordinates stand out on its squares. */
class BoardThemesTest {

    @Test
    fun `seven themes with their own ids, brown first and the default`() {
        assertEquals(listOf("brown", "wood", "blue", "green", "grey", "purple", "teal"), BoardThemes.all.map { it.id })
        assertEquals(BoardThemes.all.size, BoardThemes.ids.size)
        assertSame(BoardTheme.Brown, BoardThemes.Default)
        assertSame(BoardTheme.Brown, BoardThemes.all.first())
    }

    @Test
    fun `a theme is found by its id, and an unknown id gives the default`() {
        for (theme in BoardThemes.all) assertSame(theme, BoardThemes.byId(theme.id))
        assertSame(BoardThemes.Default, BoardThemes.byId("marble"))
        assertSame(BoardThemes.Default, BoardThemes.byId(null))
    }

    @Test
    fun `the wood theme is drawn as wood, the others flat`() {
        assertEquals(listOf("wood"), BoardThemes.all.filter { it.texture == BoardTexture.Wood }.map { it.id })
    }

    @Test
    fun `the light squares are lighter than the dark ones`() {
        for (theme in BoardThemes.all) {
            assertTrue(luminance(theme.lightSquare) > luminance(theme.darkSquare) + 0.15f, theme.id)
        }
    }

    @Test
    fun `every highlight stands out on both kinds of square`() {
        for (theme in BoardThemes.all) {
            val highlights = mapOf(
                "last move" to theme.lastMove,
                "selected" to theme.selected,
                "legal move" to theme.destination,
                "hint" to theme.hint,
                "wrong move" to theme.wrongMove,
                "correct move" to theme.correctMove,
                "check" to theme.check,
            )
            for ((what, color) in highlights) {
                assertTrue(color.alpha in 0.3f..1f, "${theme.id}: $what is too faint or too solid")
                for (square in listOf(theme.lightSquare, theme.darkSquare)) {
                    val distance = distance(over(color, square), square)
                    assertTrue(distance >= MIN_HIGHLIGHT_DISTANCE, "${theme.id}: $what is hard to see ($distance)")
                }
            }
            // The last move and the selected piece must not look alike.
            for (square in listOf(theme.lightSquare, theme.darkSquare)) {
                assertTrue(distance(over(theme.lastMove, square), over(theme.selected, square)) >= MIN_HIGHLIGHT_DISTANCE, theme.id)
            }
        }
    }

    @Test
    fun `the coordinates can be read on their squares`() {
        for (theme in BoardThemes.all) {
            assertTrue(distance(theme.coordinateOnLight, theme.lightSquare) >= MIN_TEXT_DISTANCE, "${theme.id} on light")
            assertTrue(distance(theme.coordinateOnDark, theme.darkSquare) >= MIN_TEXT_DISTANCE, "${theme.id} on dark")
        }
    }

    /** [top] painted over the solid [base]. */
    private fun over(top: Color, base: Color): Color = Color(
        red = top.red * top.alpha + base.red * (1 - top.alpha),
        green = top.green * top.alpha + base.green * (1 - top.alpha),
        blue = top.blue * top.alpha + base.blue * (1 - top.alpha),
    )

    /** How far apart two colours are, 0 to 441 on the 0..255 scale. */
    private fun distance(a: Color, b: Color): Float {
        val r = (a.red - b.red) * 255
        val g = (a.green - b.green) * 255
        val bl = (a.blue - b.blue) * 255
        return sqrt(r * r + g * g + bl * bl)
    }

    private fun luminance(c: Color) = 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue

    private companion object {
        /** A little under the brown board's last-move tint on its light square (52), which has proved easy to see. */
        const val MIN_HIGHLIGHT_DISTANCE = 45f
        const val MIN_TEXT_DISTANCE = 90f
    }
}

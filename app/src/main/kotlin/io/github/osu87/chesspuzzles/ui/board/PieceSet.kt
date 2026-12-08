package io.github.osu87.chesspuzzles.ui.board

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.painter.Painter
import android.graphics.Path as AndroidPath

/**
 * A set of piece pictures: something that can draw each of the twelve pieces at any size.
 * [SvgPieceSet] draws the SVG sets shipped with the app, [GlyphPieceSet] needs no files at all.
 */
@Stable
interface PieceSet {

    /**
     * The picture of [piece]. The board draws it into a square area, so the painter must scale to
     * the size it is given and leave its background clear. It is asked for few sizes: that of a
     * board square, half as large again for a dragged piece, a little smaller in the promotion
     * chooser. Return the same painter for as long as nothing has changed (`remember` it, or use
     * `painterResource`).
     */
    @Composable
    fun painter(piece: Piece): Painter
}

/**
 * The built-in pieces, with no artwork of their own: the device's chess symbols (♚ ♛ ♜ ♝ ♞ ♟,
 * U+265A to U+265F in the system font), filled white or near-black with an outline in the opposite
 * shade so that both colours stand out on light and dark squares. How they look depends on the
 * phone's font. They are there at once, with nothing to load, and [SvgPieceSet] falls back on
 * them when its files cannot be drawn.
 */
object GlyphPieceSet : PieceSet {

    @Composable
    override fun painter(piece: Piece): Painter =
        remember(piece) { GlyphPainter(GlyphShapes.of(piece.type), piece.color) }
}

/** Where a piece's shape came from. */
internal enum class GlyphSource {
    /** The chess symbol, asked for as text (with U+FE0E) so that it is not replaced by an emoji. */
    TextSymbol,

    /** The chess symbol on its own. */
    Symbol,

    /** The font has no outline for the symbol: a disc with the piece's letter is drawn instead. */
    Letter,
}

/**
 * A piece's shape, scaled to a square one unit wide.
 *
 * @property body the symbol as the font draws it, holes and all
 * @property silhouette the symbol with its holes filled in
 */
internal class GlyphShape(val body: Path, val silhouette: Path, val source: GlyphSource)

/** The six shapes, built once from the system font. */
internal object GlyphShapes {

    private val shapes: Map<PieceType, GlyphShape> by lazy(::build)

    fun of(type: PieceType): GlyphShape = shapes.getValue(type)

    private fun build(): Map<PieceType, GlyphShape> {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.DEFAULT
            textSize = 256f
        }
        val outlines = PieceType.entries.associateWith { outline(paint, it) }
        val boxes = outlines.mapValues { (_, outline) -> RectF().also { outline.first.computeBounds(it, true) } }

        // One scale for all six, so the pawn stays smaller than the king, and all stand on one line.
        val scale = minOf(
            GLYPH_HEIGHT / boxes.values.maxOf { it.height() },
            GLYPH_WIDTH / boxes.values.maxOf { it.width() },
        )
        return outlines.mapValues { (type, outline) ->
            val (path, source) = outline
            val box = boxes.getValue(type)
            // Fonts draw the pawn nearly as tall as the rook. A smaller one is easier to tell apart.
            val ownScale = if (type == PieceType.Pawn) scale * PAWN_SCALE else scale
            path.transform(
                Matrix().apply {
                    setTranslate(-box.centerX(), -box.bottom)
                    postScale(ownScale, ownScale)
                    postTranslate(0.5f, GLYPH_BOTTOM)
                },
            )
            GlyphShape(path.asComposePath(), silhouetteOf(path).asComposePath(), source)
        }
    }

    /** The symbol's outline as a path. Colour emoji have no outline, so one can never be used here. */
    private fun outline(paint: Paint, type: PieceType): Pair<AndroidPath, GlyphSource> {
        val symbol = when (type) {
            PieceType.King -> "♚"
            PieceType.Queen -> "♛"
            PieceType.Rook -> "♜"
            PieceType.Bishop -> "♝"
            PieceType.Knight -> "♞"
            PieceType.Pawn -> "♟"
        }
        // U+FE0E asks for the text form: the pawn also exists as an emoji.
        for ((text, source) in listOf("$symbol︎" to GlyphSource.TextSymbol, symbol to GlyphSource.Symbol)) {
            val path = AndroidPath()
            paint.getTextPath(text, 0, text.length, 0f, 0f, path)
            if (!path.isEmpty) return path to source
        }
        return letterDisc(paint, type) to GlyphSource.Letter
    }

    /** A disc with the piece's letter cut out of it. */
    private fun letterDisc(paint: Paint, type: PieceType): AndroidPath {
        val letter = when (type) {
            PieceType.King -> "K"
            PieceType.Queen -> "Q"
            PieceType.Rook -> "R"
            PieceType.Bishop -> "B"
            PieceType.Knight -> "N"
            PieceType.Pawn -> "P"
        }
        val text = AndroidPath()
        paint.getTextPath(letter, 0, 1, 0f, 0f, text)
        val box = RectF().also { text.computeBounds(it, true) }
        val radius = if (type == PieceType.Pawn) 0.85f * paint.textSize else paint.textSize
        return AndroidPath().apply {
            fillType = AndroidPath.FillType.EVEN_ODD
            addCircle(box.centerX(), box.centerY(), radius, AndroidPath.Direction.CW)
            addPath(text)
        }
    }

    /** [path] with every hole filled in: each of its contours on its own, joined together. */
    private fun silhouetteOf(path: AndroidPath): AndroidPath {
        val silhouette = AndroidPath()
        val measure = PathMeasure(path, true)
        do {
            val contour = AndroidPath()
            if (measure.length > 0f && measure.getSegment(0f, measure.length, contour, true)) {
                contour.close()
                if (!silhouette.op(contour, AndroidPath.Op.UNION)) return path
            }
        } while (measure.nextContour())
        return if (silhouette.isEmpty) path else silhouette
    }

    // In units of a board square.
    private const val GLYPH_HEIGHT = 0.75f
    private const val GLYPH_WIDTH = 0.78f
    private const val GLYPH_BOTTOM = 0.885f
    private const val PAWN_SCALE = 0.9f
}

/**
 * Draws a symbol in three steps: a thick outline around the whole shape, the shape filled with the
 * line colour (which leaves the symbol's inner lines in that colour), and the symbol itself on top.
 */
private class GlyphPainter(private val shape: GlyphShape, color: PieceColor) : Painter() {

    private val fill = if (color == PieceColor.White) WhiteFill else BlackFill
    private val line = if (color == PieceColor.White) WhiteLine else BlackLine

    // Half of the stroke ends up under the symbol, so what shows is half this width.
    private val outline = Stroke(
        width = if (color == PieceColor.White) 0.060f else 0.044f,
        join = StrokeJoin.Round,
    )

    override val intrinsicSize: Size get() = Size.Unspecified

    override fun DrawScope.onDraw() {
        scale(size.minDimension, pivot = Offset.Zero) {
            drawPath(shape.silhouette, line, style = outline)
            drawPath(shape.silhouette, line)
            drawPath(shape.body, fill)
        }
    }

    private companion object {
        val WhiteFill = Color(0xFFFFFFFF)
        val WhiteLine = Color(0xFF1F1F1F)
        val BlackFill = Color(0xFF262626)
        val BlackLine = Color(0xFFEDEDED)
    }
}

package io.github.osu87.chesspuzzles.ui.board

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.caverock.androidsvg.SVG
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The SVG piece sets shipped with the app: reading them, drawing them, and keeping the drawings. */
@RunWith(AndroidJUnit4::class)
class SvgPieceSetTest {

    @get:Rule
    val rule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val harness by lazy { BoardHarness(rule, BoardPosition.Start) }

    /** Every test starts as the app does: with no set read yet. */
    @Before
    fun forgetTheSets() {
        val deadline = SystemClock.uptimeMillis() + TIMEOUT_MILLIS
        while (!SvgPieceStore.isIdle && SystemClock.uptimeMillis() < deadline) Thread.sleep(10)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { SvgPieceStore.clear() }
    }

    @Test
    fun theCatalogIsReadFromTheApp() {
        val catalog = runBlocking { PieceSetCatalog.load(context) }

        assertEquals(listOf("cburnett", "chessnut", "rhosgfx", "fantasy", "celtic"), catalog.sets.map { it.id })
        assertEquals(SvgPieceSet.Default.id, catalog.defaultSet)
    }

    @Test
    fun everyPieceOfEverySetIsDrawnWholeCentredAndInItsColour() {
        val catalog = runBlocking { PieceSetCatalog.load(context) }
        val problems = ArrayList<String>()

        for (set in catalog.sets) {
            // How long the board stays without pieces the first time a set is used: reading the
            // twelve files and drawing them the size of a square on a phone. Written to the log.
            val started = SystemClock.elapsedRealtime()
            val documents = SvgPieceStore.Pieces.associateWith { piece ->
                val name = "${set.id}/${SvgPieceSet.fileName(piece)}"
                parseSvg(read("${SvgPieceStore.ASSET_FOLDER}/$name"), name)
            }
            val parsed = SystemClock.elapsedRealtime()
            for (svg in documents.values) renderSvg(svg, 135)
            val done = SystemClock.elapsedRealtime()
            Log.i(TAG, "${set.id}: read in ${parsed - started} ms, drawn at 135 px in ${done - parsed} ms")

            val brightness = HashMap<Piece, Float>()
            for ((piece, svg) in documents) {
                val name = "${set.id}/${SvgPieceSet.fileName(piece)}"
                val drawn = measure(renderSvg(svg, 96))
                brightness[piece] = drawn.brightness

                // A blank or a blob, as a file the library cannot draw would give.
                if (drawn.cover !in 0.15f..0.60f) problems += "$name covers ${drawn.cover} of its square"
                // Cut off at an edge, or pushed to one side.
                if (drawn.onEdge > 0) problems += "$name touches the edge of its square in ${drawn.onEdge} places"
                if (abs(drawn.offCentre) > 0.04f) problems += "$name is ${drawn.offCentre} of a square off centre"
                // Scaled from the viewBox: as large in a small square as in a large one. A width and
                // height in the file, which only some files have, must not fix its size.
                for (side in intArrayOf(48, 203)) {
                    val cover = measure(renderSvg(svg, side)).cover
                    if (abs(cover - drawn.cover) > 0.05f) problems += "$name covers $cover at $side px, ${drawn.cover} at 96 px"
                }
            }
            for (type in PieceType.entries) {
                val white = brightness.getValue(Piece(PieceColor.White, type))
                val black = brightness.getValue(Piece(PieceColor.Black, type))
                // Fills and gradients that went missing would leave both colours black.
                if (white - black < 40f) problems += "${set.id}: the white $type ($white) is no lighter than the black one ($black)"
            }
        }

        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
    }

    @Test
    fun aSmoothCurveAfterALineIsDrawnAsTheStandardSays() {
        val drawn = renderSvg(parseSvg(SMOOTH_AFTER_LINE, "test"), 100)

        // Under the arch, which starts level at (60, 50) and rises from there.
        assertEquals(255, drawn.getPixel(62, 58) ushr 24)
        // Well inside and well outside the shape.
        assertEquals(255, drawn.getPixel(30, 70) ushr 24)
        assertEquals(0, drawn.getPixel(62, 30) ushr 24)
    }

    @Test
    fun theLibraryStillNeedsItsSmoothCurvesWrittenOut() {
        val drawn = renderSvg(SVG.getFromString(SMOOTH_AFTER_LINE), 100)

        // The library starts the arch downward instead, which leaves this point outside the shape.
        assertEquals(
            0,
            drawn.getPixel(62, 58) ushr 24,
            "AndroidSVG now draws a smooth curve after a line as the standard says: SvgPathFix.kt can go",
        )
        assertEquals(255, drawn.getPixel(30, 70) ushr 24)
    }

    @Test
    fun aFileWithoutAViewBoxOrThatIsNotSvgIsRefused() {
        assertFailsWith<Exception> {
            parseSvg("""<svg xmlns="http://www.w3.org/2000/svg" width="45" height="45"><path d="M0 0h9v9z"/></svg>""", "test")
        }
        assertFailsWith<Exception> { parseSvg("not a picture", "test") }
    }

    @Test
    fun theBoardShowsAnSvgSetOnEverySquareThatHasAPiece() {
        harness.showCoordinates = false
        harness.show()
        val systemPieces = harness.picture()

        harness.change { pieceSet = SvgPieceSet.Default }
        awaitSet(SvgPieceSet.Default.id, SvgSetStatus.Ready)

        val changed = harness.picture().differences(systemPieces)
        val board = harness.boardBounds()
        for (index in 0 until 64) {
            val square = Square(index)
            val area = harness.bounds(square.name).translate(-board.left, -board.top)
            val count = changed.count { (x, y) -> x >= area.left && x < area.right && y >= area.top && y < area.bottom }
            if (BoardPosition.Start[square] == null) {
                assertEquals(0, count, "Something was drawn on the empty square $square")
            } else {
                assertTrue(count > area.width * area.height * 0.03f, "The piece on $square was not drawn: $count pixels changed")
            }
        }
    }

    @Test
    fun aSetThatCannotBeReadIsShownWithTheSystemPieces() {
        harness.pieceSet = SvgPieceSet("no-such-set")
        harness.show()
        awaitSet("no-such-set", SvgSetStatus.Failed)
        val shown = harness.picture()

        harness.change { pieceSet = GlyphPieceSet }

        assertTrue(harness.picture().sameAs(shown))
    }

    @Test
    fun piecesAreDrawnAgainOnlyForANewSizeOrANewSet() {
        var side by mutableStateOf(320.dp)
        var pieceSet: PieceSet by mutableStateOf(SvgPieceSet("cburnett"))
        var bottomSide by mutableStateOf(PieceColor.White)
        var position by mutableStateOf(BoardPosition.Start)
        val before = SvgPieceStore.renderCount.get()
        fun drawings(): Int {
            settle()
            return SvgPieceStore.renderCount.get() - before
        }

        rule.setContent {
            Box(Modifier.size(side)) {
                ChessBoard(position, bottomSide = bottomSide, movableSide = PieceColor.White, pieceSet = pieceSet)
            }
        }
        assertEquals(1, drawings(), "A set is drawn once when it is first shown")

        rule.runOnUiThread { bottomSide = PieceColor.Black }
        assertEquals(1, drawings(), "Flipping the board")
        rule.runOnUiThread { position = BoardPosition.fromFen("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR") }
        assertEquals(1, drawings(), "A piece sliding to another square")
        rule.runOnUiThread { bottomSide = PieceColor.White }
        assertEquals(1, drawings(), "Flipping the board back")

        rule.runOnUiThread { side = 240.dp }
        assertEquals(2, drawings(), "A smaller board needs smaller pictures")
        rule.runOnUiThread { side = 320.dp }
        assertEquals(2, drawings(), "The first size is still there")

        rule.runOnUiThread { pieceSet = SvgPieceSet("celtic") }
        assertEquals(3, drawings(), "Another set")
        rule.runOnUiThread { pieceSet = SvgPieceSet("cburnett") }
        assertEquals(3, drawings(), "The first set is still there")

        // A dragged piece is drawn larger: one more size, however far it is dragged and however
        // many sizes it passes through on its way back to its square.
        val board = rule.onNodeWithTag(BoardTestTags.Board)
        repeat(2) {
            board.performTouchInput {
                down(Offset(width * 3.5f / 8f, height * 6.5f / 8f))
                for (step in 1..8) moveTo(Offset(width * 3.5f / 8f, height * (6.5f - step * 0.4f) / 8f))
            }
            assertEquals(4, drawings(), "A piece being dragged")
            board.performTouchInput { up() }
            assertEquals(4, drawings(), "A dragged piece going back to its square")
        }
    }

    private fun read(path: String): String = context.assets.open(path).bufferedReader().use { it.readText() }

    /** Waits until the board has asked for all it needs and has it. */
    private fun settle() {
        rule.waitForIdle()
        rule.waitUntil(TIMEOUT_MILLIS) { SvgPieceStore.isIdle }
        rule.waitForIdle()
    }

    private fun awaitSet(id: String, status: SvgSetStatus) {
        val set = rule.runOnUiThread<SvgSet> { SvgPieceStore.set(context.assets, id) }
        rule.waitUntil(TIMEOUT_MILLIS) { set.status == status && SvgPieceStore.isIdle }
        rule.waitForIdle()
    }

    /**
     * What a drawn piece measures.
     *
     * @property cover how much of the square it covers, 0 to 1
     * @property onEdge how many of its pixels lie on the outermost line of the square
     * @property offCentre how far its middle is right of the square's middle, in squares
     * @property brightness how light it is on average, 0 (black) to 255 (white)
     */
    private class Measured(val cover: Float, val onEdge: Int, val offCentre: Float, val brightness: Float)

    private fun measure(bitmap: Bitmap): Measured {
        val side = bitmap.width
        val pixels = IntArray(side * side)
        bitmap.getPixels(pixels, 0, side, 0, 0, side, side)
        var solid = 0
        var onEdge = 0
        var left = side
        var right = -1
        var light = 0.0
        for (y in 0 until side) {
            for (x in 0 until side) {
                val pixel = pixels[y * side + x]
                if (pixel ushr 24 < 128) continue
                solid++
                if (x == 0 || y == 0 || x == side - 1 || y == side - 1) onEdge++
                if (x < left) left = x
                if (x > right) right = x
                light += 0.299 * (pixel shr 16 and 0xFF) + 0.587 * (pixel shr 8 and 0xFF) + 0.114 * (pixel and 0xFF)
            }
        }
        if (solid == 0) return Measured(0f, 0, 0f, 0f)
        return Measured(
            cover = solid.toFloat() / (side * side),
            onEdge = onEdge,
            offCentre = (left + right + 1) / 2f / side - 0.5f,
            brightness = (light / solid).toFloat(),
        )
    }

    private companion object {
        const val TAG = "SvgPieceSetTest"
        const val TIMEOUT_MILLIS = 10_000L

        /**
         * A flat-bottomed shape with two arches on top. The second arch is a smooth curve straight
         * after a horizontal line, so it starts level, at (60, 50), and rises to its top near (75, 32).
         */
        const val SMOOTH_AFTER_LINE =
            """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100"><path d="M10 50C10 0 50 0 50 50H60s15-40 30 0V90H10z"/></svg>"""
    }
}

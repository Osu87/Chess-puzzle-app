package io.github.osu87.chesspuzzles.ui.board

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.caverock.androidsvg.RenderOptions
import com.caverock.androidsvg.SVG
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A piece set made of SVG files shipped with the app: the twelve files `wK.svg` … `bP.svg` in the
 * folder `assets/pieces/<id>/`. [PieceSetCatalog] lists the sets there are.
 *
 * The files are read and drawn in the background, so the board is shown without pieces for a
 * moment the first time a set is used. Each piece is drawn once for each size it is needed in
 * and kept as a bitmap. If any file of the set is missing or cannot be drawn, the whole set is
 * shown with [GlyphPieceSet] instead.
 */
@Immutable
data class SvgPieceSet(val id: String) : PieceSet {

    @Composable
    override fun painter(piece: Piece): Painter {
        val assets = LocalContext.current.applicationContext.assets
        val fallback = GlyphPieceSet.painter(piece)
        return remember(id, piece, fallback) { SvgPiecePainter(SvgPieceStore.set(assets, id), piece, fallback) }
    }

    companion object {

        /** The set the board uses unless told otherwise: Cburnett, the `defaultSet` of the catalog. */
        val Default = SvgPieceSet("cburnett")

        /** The name of [piece]'s file in a set's folder, such as "wN.svg". */
        internal fun fileName(piece: Piece): String {
            val color = if (piece.color == PieceColor.White) 'w' else 'b'
            val type = when (piece.type) {
                PieceType.King -> 'K'
                PieceType.Queen -> 'Q'
                PieceType.Rook -> 'R'
                PieceType.Bishop -> 'B'
                PieceType.Knight -> 'N'
                PieceType.Pawn -> 'P'
            }
            return "$color$type.svg"
        }
    }
}

/** Draws one piece of an SVG set from the set's bitmaps, or with [fallback] if the set is broken. */
private class SvgPiecePainter(
    private val set: SvgSet,
    private val piece: Piece,
    private val fallback: Painter,
) : Painter() {

    private var alpha = 1f

    override val intrinsicSize: Size get() = Size.Unspecified

    override fun applyAlpha(alpha: Float): Boolean {
        this.alpha = alpha
        return true
    }

    override fun DrawScope.onDraw() {
        val side = size.minDimension.roundToInt()
        if (side < 1) return
        if (set.status == SvgSetStatus.Failed) {
            with(fallback) { draw(size, alpha) }
            return
        }
        // Null while the set is still being read: nothing is drawn, and this is drawn again when it is ready.
        val bitmap = set.bitmap(piece, side) ?: return
        drawImage(
            image = bitmap,
            dstOffset = IntOffset(((size.width - side) / 2f).roundToInt(), ((size.height - side) / 2f).roundToInt()),
            dstSize = IntSize(side, side),
            alpha = alpha,
        )
    }
}

internal enum class SvgSetStatus { Loading, Ready, Failed }

/** The twelve pieces of a set as bitmaps [side] pixels wide, in the order of [SvgPieceStore.Pieces]. */
internal class RenderedPieces(val side: Int, val bitmaps: List<ImageBitmap>) {
    val bytes: Long = 4L * side * side * bitmaps.size

    /** When these were last drawn, by [SvgPieceStore]'s count. */
    var lastUsed = 0L
}

/** One set in memory: whether it could be read, and its pieces in each size asked for so far. */
@Stable
internal class SvgSet(val id: String, private val assets: AssetManager) {

    var status by mutableStateOf(SvgSetStatus.Loading)
        private set

    /** The sizes drawn so far, by width in pixels. */
    var sizes by mutableStateOf<Map<Int, RenderedPieces>>(emptyMap())
        private set

    /** The sizes being drawn right now. */
    private val requested = HashSet<Int>()

    /** The parsed files. Touched only by [SvgPieceStore]'s background thread. */
    private var documents: List<SVG>? = null

    /**
     * The bitmap of [piece], [side] pixels wide. Called while drawing. If that size has not been
     * drawn yet it is asked for, and until it arrives the nearest size there is comes back
     * instead, or null if there is none. Whoever is drawing is told to draw again when it arrives.
     */
    fun bitmap(piece: Piece, side: Int): ImageBitmap? {
        val all = sizes
        val index = SvgPieceStore.Pieces.indexOf(piece)
        all[side]?.let { exact ->
            exact.lastUsed = SvgPieceStore.tick()
            return exact.bitmaps[index]
        }
        request(side)
        return all.values.minByOrNull { abs(it.side - side) }?.bitmaps?.get(index)
    }

    private fun request(side: Int) {
        if (!requested.add(side)) return
        SvgPieceStore.launch {
            val rendered = try {
                SvgPieceStore.inBackground { render(side) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed(e)
            } catch (e: LinkageError) {
                // The SVG library calling something this version of Android no longer has.
                failed(e)
            }
            requested -= side
            if (rendered == null) {
                status = SvgSetStatus.Failed
                sizes = emptyMap()
            } else {
                rendered.lastUsed = SvgPieceStore.tick()
                sizes = sizes + (side to rendered)
                status = SvgSetStatus.Ready
                SvgPieceStore.trim(keep = rendered)
            }
        }
    }

    private fun failed(cause: Throwable): RenderedPieces? {
        Log.w(TAG, "Piece set '$id' cannot be drawn; using the built-in pieces instead", cause)
        return null
    }

    /** Forgets one size, to free memory. It is drawn again if it is asked for again. */
    fun drop(rendered: RenderedPieces) {
        sizes = sizes - rendered.side
    }

    /** Draws all twelve pieces [side] pixels wide. Runs on the background thread. */
    private fun render(side: Int): RenderedPieces {
        val parsed = documents ?: SvgPieceStore.Pieces.map(::read).also { documents = it }
        val bitmaps = parsed.map { svg ->
            val bitmap = renderSvg(svg, side)
            bitmap.prepareToDraw()
            bitmap.asImageBitmap()
        }
        SvgPieceStore.renderCount.incrementAndGet()
        return RenderedPieces(side, bitmaps)
    }

    private fun read(piece: Piece): SVG {
        val path = "${SvgPieceStore.ASSET_FOLDER}/$id/${SvgPieceSet.fileName(piece)}"
        return parseSvg(assets.open(path).bufferedReader().use { it.readText() }, path)
    }

    private companion object {
        const val TAG = "SvgPieceSet"
    }
}

/**
 * Reads the text of an SVG file, [name] being what to call it if it is no good.
 *
 * @throws Exception if the text is not SVG the library can read, or has no viewBox
 */
internal fun parseSvg(text: String, name: String): SVG {
    // See SvgPathFix.kt for what is put right first, and why.
    val svg = SVG.getFromString(expandSmoothCurvesInSvg(text))
    // The picture is scaled from its viewBox. A width and height on the file, which only some
    // files have, would fix its size in pixels instead, so they are replaced.
    requireNotNull(svg.documentViewBox) { "$name has no viewBox" }
    svg.setDocumentWidth("100%")
    svg.setDocumentHeight("100%")
    return svg
}

/** Draws [svg], as read by [parseSvg], into a new bitmap [side] pixels square, scaled to fit. */
internal fun renderSvg(svg: SVG, side: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    svg.renderToCanvas(Canvas(bitmap), RenderOptions.create().viewPort(0f, 0f, side.toFloat(), side.toFloat()))
    return bitmap
}

/**
 * Every SVG set used since the app started, shared by all boards. Sets and bitmaps are handed out
 * and changed on the main thread only; reading and drawing the files happens on one background
 * thread, one size of one set at a time.
 */
internal object SvgPieceStore {

    const val ASSET_FOLDER = "pieces"

    /** The twelve pieces, in the order their bitmaps are kept in. */
    val Pieces: List<Piece> = PieceColor.entries.flatMap { color -> PieceType.entries.map { Piece(color, it) } }

    /** How many times a set has been drawn at some size. For tests. */
    val renderCount = AtomicInteger(0)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val background = Dispatchers.Default.limitedParallelism(1)
    private val sets = HashMap<String, SvgSet>()
    private val working = AtomicInteger(0)
    private var clock = 0L

    /** True when nothing is being read or drawn. For tests, which wait for this before looking. */
    val isIdle: Boolean get() = working.get() == 0

    fun set(assets: AssetManager, id: String): SvgSet = sets.getOrPut(id) { SvgSet(id, assets) }

    fun tick(): Long = ++clock

    fun launch(block: suspend () -> Unit) {
        working.incrementAndGet()
        scope.launch {
            try {
                block()
            } finally {
                working.decrementAndGet()
            }
        }
    }

    suspend fun <T> inBackground(block: () -> T): T = withContext(background) { block() }

    /** Keeps the bitmaps within [BUDGET_BYTES] by forgetting the sizes drawn longest ago, but never [keep]. */
    fun trim(keep: RenderedPieces) {
        val all = sets.values.flatMap { set -> set.sizes.values.map { set to it } }.sortedBy { it.second.lastUsed }
        var total = all.sumOf { it.second.bytes }
        for ((set, rendered) in all) {
            if (total <= BUDGET_BYTES) break
            if (rendered === keep) continue
            set.drop(rendered)
            total -= rendered.bytes
        }
    }

    /** Forgets everything, as after a fresh start of the app. For tests. */
    fun clear() {
        sets.clear()
    }

    /** About 70 kB for a piece on a phone: room for every set in a few sizes. */
    private const val BUDGET_BYTES = 24L * 1024 * 1024
}

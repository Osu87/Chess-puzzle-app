package io.github.osu87.chesspuzzles.ui.board

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Writing out the smooth curves that AndroidSVG draws wrongly (see SvgPathFix.kt). */
class SvgPathFixTest {

    @Test
    fun `a relative smooth curve after a line gets the reached point as its control point`() {
        assertEquals("M0 0h10c0 0 5-5 10 0", expandSmoothCurves("M0 0h10s5-5 10 0"))
        assertEquals("M0 0v10c0 0 5-5 10 0", expandSmoothCurves("M0 0v10s5-5 10 0"))
        assertEquals("M0 0l3 4c0 0 5-5 10 0", expandSmoothCurves("M0 0l3 4s5-5 10 0"))
    }

    @Test
    fun `an absolute smooth curve after a line gets the reached point as its control point`() {
        assertEquals("M10 20V30C10 30 40 50 60 70", expandSmoothCurves("M10 20V30S40 50 60 70"))
        assertEquals("M10 20H35C35 20 40 50 60 70", expandSmoothCurves("M10 20H35S40 50 60 70"))
        assertEquals("M10 20h5v-8C15 12 40 50 60 70", expandSmoothCurves("M10 20h5v-8S40 50 60 70"))
    }

    @Test
    fun `a smooth curve straight after the start of a path is written out too`() {
        assertEquals("M10 20C10 20 1 2 3 4", expandSmoothCurves("M10 20S1 2 3 4"))
        assertEquals("m10 20c0 0 1 2 3 4", expandSmoothCurves("m10 20s1 2 3 4"))
    }

    @Test
    fun `a smooth curve after a curve is left alone`() {
        assertEquals("M0 0c1 1 2 2 3 3s1 1 2 2", expandSmoothCurves("M0 0c1 1 2 2 3 3s1 1 2 2"))
        assertEquals("M0 0C1 1 2 2 3 3S4 4 5 5", expandSmoothCurves("M0 0C1 1 2 2 3 3S4 4 5 5"))
        assertEquals("M0 0c1 1 2 2 3 3s1 1 2 2S9 9 8 8", expandSmoothCurves("M0 0c1 1 2 2 3 3s1 1 2 2S9 9 8 8"))
    }

    @Test
    fun `further curves after a rewritten one keep their meaning`() {
        // Without the added "s" the next four numbers would be read as part of a "c".
        assertEquals("M0 0h5c0 0 1 1 2 2 s3 3 4 4", expandSmoothCurves("M0 0h5s1 1 2 2 3 3 4 4"))
        assertEquals("M0 0h5C5 0 1 1 2 2 S3 3 4 4", expandSmoothCurves("M0 0h5S1 1 2 2 3 3 4 4"))
        // A command letter of its own needs nothing added.
        assertEquals("M0 0h5c0 0 1 1 2 2s3 3 4 4", expandSmoothCurves("M0 0h5s1 1 2 2s3 3 4 4"))
    }

    @Test
    fun `a smooth quadratic curve is written out after anything but a quadratic curve`() {
        assertEquals("M0 0l5 5q0 0 5 5", expandSmoothCurves("M0 0l5 5t5 5"))
        assertEquals("M1 2L3 4Q3 4 5 6", expandSmoothCurves("M1 2L3 4T5 6"))
        assertEquals("M0 0q1 1 2 2t5 5", expandSmoothCurves("M0 0q1 1 2 2t5 5"))
        assertEquals("M0 0h4q0 0 5 5 t1 1", expandSmoothCurves("M0 0h4t5 5 1 1"))
        // A cubic curve before a smooth quadratic one does not count, nor the other way round.
        assertEquals("M0 0c1 1 2 2 3 3q0 0 5 5", expandSmoothCurves("M0 0c1 1 2 2 3 3t5 5"))
        assertEquals("M0 0q1 1 2 2c0 0 1 1 3 3", expandSmoothCurves("M0 0q1 1 2 2s1 1 3 3"))
    }

    @Test
    fun `the reached point is followed through every kind of segment`() {
        // Relative and absolute moves, with further pairs after a move being lines.
        assertEquals("m5 5 5 5C10 10 1 1 2 2", expandSmoothCurves("m5 5 5 5S1 1 2 2"))
        assertEquals("M5 5 7 9C7 9 1 1 2 2", expandSmoothCurves("M5 5 7 9S1 1 2 2"))
        // Closing a path goes back to where it started.
        assertEquals("M10 10h5v5zC10 10 1 1 2 2", expandSmoothCurves("M10 10h5v5zS1 1 2 2"))
        assertEquals("M10 10h5v5zm1 1h1C12 11 1 1 2 2", expandSmoothCurves("M10 10h5v5zm1 1h1S1 1 2 2"))
        // Curves and arcs end at their last pair of numbers.
        assertEquals("M0 0c1 1 2 2 3 4h1C4 4 1 1 2 2", expandSmoothCurves("M0 0c1 1 2 2 3 4h1S1 1 2 2"))
        assertEquals("M0 0q1 1 6 7v1C6 8 1 1 2 2", expandSmoothCurves("M0 0q1 1 6 7v1S1 1 2 2"))
        assertEquals("M0 0a5 5 0 0 1 10 0C10 0 1 1 2 2", expandSmoothCurves("M0 0a5 5 0 0 1 10 0S1 1 2 2"))
        assertEquals("M1 1A5 5 0 0 1 8 9C8 9 1 1 2 2", expandSmoothCurves("M1 1A5 5 0 0 1 8 9S1 1 2 2"))
    }

    @Test
    fun `numbers run together as minified files have them are told apart`() {
        assertEquals("M.5.5h1C1.5 0.5 2 2 3 3", expandSmoothCurves("M.5.5h1S2 2 3 3"))
        assertEquals("M1-2h1C2 -2 2 2 3 3", expandSmoothCurves("M1-2h1S2 2 3 3"))
        assertEquals("M1e1 0h0C10 0 1 1 2 2", expandSmoothCurves("M1e1 0h0S1 1 2 2"))
        assertEquals("M0,0 h10 c0 0 5,-5 10,0", expandSmoothCurves("M0,0 h10 s5,-5 10,0"))
        // An arc's two flags are single digits that need no space after them.
        assertEquals("M0 0a5 5 0 0110 0C10 0 1 1 2 2", expandSmoothCurves("M0 0a5 5 0 0110 0S1 1 2 2"))
        assertEquals("M0 0a5 5 0 10.5 2C0.5 2 1 1 2 2", expandSmoothCurves("M0 0a5 5 0 10.5 2S1 1 2 2"))
    }

    @Test
    fun `sums of many decimals do not grow a tail`() {
        assertEquals("M0 0h.1h.2C0.3 0 1 1 2 2", expandSmoothCurves("M0 0h.1h.2S1 1 2 2"))
    }

    @Test
    fun `path data that is not well formed is not touched`() {
        assertNull(expandSmoothCurves("M0 0x5"))
        assertNull(expandSmoothCurves("5 5"))
        assertNull(expandSmoothCurves("M0 0s1 1 2"))
        assertNull(expandSmoothCurves("M0 0z5 5"))
        assertNull(expandSmoothCurves("M0 0a5 5 0 2 1 10 0"))
        assertEquals("", expandSmoothCurves(""))

        val broken = """<svg viewBox="0 0 1 1"><path d="M0 0h1s1 1"/></svg>"""
        assertEquals(broken, expandSmoothCurvesInSvg(broken))
    }

    @Test
    fun `only the path data of a file is rewritten`() {
        val svg = """<svg viewBox="0 0 45 45" id="s1 1"><path id="h2s3" d="M0 0h10s5-5 10 0" style="fill:#fff"/>""" +
            """<path fill="none" d='M1 1v2S3 4 5 6'/><rect width="5" height="5"/></svg>"""
        val fixed = """<svg viewBox="0 0 45 45" id="s1 1"><path id="h2s3" d="M0 0h10c0 0 5-5 10 0" style="fill:#fff"/>""" +
            """<path fill="none" d='M1 1v2C1 3 3 4 5 6'/><rect width="5" height="5"/></svg>"""
        assertEquals(fixed, expandSmoothCurvesInSvg(svg))
        // Doing it twice changes nothing more.
        assertEquals(fixed, expandSmoothCurvesInSvg(fixed))
    }

    @Test
    fun `every path of every piece file can be read, and the six files with the fault are rewritten`() {
        val changed = ArrayList<String>()
        var paths = 0
        for (file in pieceFiles()) {
            val text = file.readText()
            for (match in Regex("""\sd\s*=\s*(["'])(.*?)\1""", RegexOption.DOT_MATCHES_ALL).findAll(text)) {
                assertNotNull(expandSmoothCurves(match.groupValues[2]), "A path in ${file.path} could not be read")
                paths++
            }
            val fixed = expandSmoothCurvesInSvg(text)
            if (fixed != text) {
                changed += file.relativeTo(folder).invariantSeparatorsPath
                assertEquals(fixed, expandSmoothCurvesInSvg(fixed), "${file.path} changes again the second time")
            }
        }
        assertTrue(paths >= 60, "Only $paths paths were found in the piece files")
        // A smooth curve straight after a horizontal or vertical line: what the library draws wrongly.
        val faulty = listOf("cburnett/bK.svg", "cburnett/bN.svg", "cburnett/wK.svg", "cburnett/wN.svg", "fantasy/bP.svg", "fantasy/wP.svg")
        assertTrue(changed.containsAll(faulty), "Rewritten: $changed")
        // The others have a smooth curve after some other segment. Writing it out changes nothing
        // about the picture, and most files have no such curve at all.
        assertEquals(
            listOf(
                "fantasy/bB.svg", "fantasy/bQ.svg", "fantasy/bR.svg", "fantasy/wB.svg", "fantasy/wQ.svg", "fantasy/wR.svg",
                "rhosgfx/bQ.svg", "rhosgfx/wQ.svg",
            ),
            (changed - faulty.toSet()).sorted(),
        )
    }

    /** Where the piece sets are in the source: Gradle runs the tests in the module's folder. */
    private val folder = File("src/main/assets/pieces")

    /** The SVG files of every set. */
    private fun pieceFiles(): List<File> {
        val files = folder.walkTopDown().filter { it.extension == "svg" }.toList()
        assertEquals(60, files.size, "The piece files were looked for in ${folder.absolutePath}")
        return files
    }
}

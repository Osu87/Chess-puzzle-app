package io.github.osu87.chesspuzzles.ui.board

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The list of SVG piece sets, checked against the files that are shipped. */
class PieceSetCatalogTest {

    private val folder = File("src/main/assets/pieces")
    private val catalog = PieceSetCatalog.parse(File(folder, "index.json").readText())

    private val pieces = PieceColor.entries.flatMap { color -> PieceType.entries.map { Piece(color, it) } }

    @Test
    fun `the shipped catalog lists the five sets`() {
        assertEquals(listOf("cburnett", "chessnut", "rhosgfx", "fantasy", "celtic"), catalog.sets.map { it.id })
        assertEquals(listOf("Cburnett", "Chessnut", "RhosGFX", "Fantasy", "Celtic"), catalog.sets.map { it.name })
        for (set in catalog.sets) {
            assertTrue(set.credit.isNotBlank(), "${set.id} has no credit line")
            assertEquals(SvgPieceSet(set.id), set.pieceSet)
        }
    }

    @Test
    fun `the board's default set is the catalog's`() {
        assertEquals(catalog.defaultSet, SvgPieceSet.Default.id)
        assertTrue(catalog.sets.any { it.id == catalog.defaultSet })
        assertEquals("pieces/index.json", PieceSetCatalog.ASSET_PATH)
    }

    @Test
    fun `fields the app does not use are skipped, missing ones are an error`() {
        val json = """{"defaultSet":"a","extra":[1,2],"sets":[{"id":"a","name":"A","credit":"By someone","license":"MIT"}]}"""
        assertEquals(PieceSetCatalog("a", listOf(PieceSetInfo("a", "A", "By someone"))), PieceSetCatalog.parse(json))
        assertFailsWith<Exception> { PieceSetCatalog.parse("""{"defaultSet":"a","sets":[{"id":"a"}]}""") }
        assertFailsWith<Exception> { PieceSetCatalog.parse("not json") }
    }

    @Test
    fun `a piece's file is named by its colour and its letter`() {
        assertEquals(
            listOf("wK.svg", "wQ.svg", "wR.svg", "wB.svg", "wN.svg", "wP.svg", "bK.svg", "bQ.svg", "bR.svg", "bB.svg", "bN.svg", "bP.svg"),
            pieces.map { SvgPieceSet.fileName(it) },
        )
    }

    @Test
    fun `every set has its twelve files, each with a square viewBox to scale from`() {
        for (set in catalog.sets) {
            val files = File(folder, set.id).list().orEmpty().toSet()
            assertEquals(pieces.map { SvgPieceSet.fileName(it) }.toSet(), files, "The files of ${set.id}")
            for (name in files) {
                val text = File(folder, "${set.id}/$name").readText()
                val viewBox = assertNotNull(
                    Regex("""viewBox\s*=\s*["']([^"']+)["']""").find(text),
                    "${set.id}/$name has no viewBox",
                ).groupValues[1].trim().split(Regex("""[\s,]+""")).map(String::toDouble)
                assertEquals(4, viewBox.size, "${set.id}/$name")
                assertEquals(viewBox[2], viewBox[3], "${set.id}/$name is not square")
                assertTrue(viewBox[2] > 0.0, "${set.id}/$name")
            }
        }
    }
}

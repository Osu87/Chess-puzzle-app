package io.github.osu87.chesspuzzles.ui.about

import io.github.osu87.chesspuzzles.ui.board.PieceSetCatalog
import java.io.File
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The About screen's content, built from the index files that ship with the app. */
class AboutDataTest {

    private val assets = File("src/main/assets")
    private val content = AboutData.build(
        piecesJson = File(assets, AboutData.PIECES_INDEX).readText(),
        soundsJson = File(assets, AboutData.SOUNDS_INDEX).readText(),
    )

    private fun AboutCredit.text() = (listOf(title) + lines + licenseName + links.map { it.label + " " + it.url }).joinToString("\n")

    @Test
    fun `every piece set in the index is credited with its author and licence`() {
        val catalog = PieceSetCatalog.parse(File(assets, AboutData.PIECES_INDEX).readText())
        assertEquals(catalog.sets.map { "${it.name} pieces" }, content.pieceSets.map { it.title })
        assertEquals(PieceSetCatalog.SHIPPED_IDS, catalog.sets.map { it.id })
        for ((set, credit) in catalog.sets.zip(content.pieceSets)) {
            assertTrue(set.credit in credit.lines, "${set.id} has no credit line")
        }
        val byTitle = content.pieceSets.associateBy { it.title }
        assertTrue("Colin M.L. Burnett" in byTitle.getValue("Cburnett pieces").text())
        assertEquals("GNU General Public License, version 2 or later", byTitle.getValue("Cburnett pieces").licenseName)
        assertTrue("Copyright 2015 Alexis Luengas" in byTitle.getValue("Chessnut pieces").text())
        // Maurizio Monge asks to be credited, and RhosGFX for a link to the itch.io page.
        for (title in listOf("Fantasy pieces", "Celtic pieces")) {
            assertTrue("Maurizio Monge" in byTitle.getValue(title).text(), title)
            assertEquals("licenses/MIT.txt", byTitle.getValue(title).licenseFile)
        }
        assertTrue(byTitle.getValue("RhosGFX pieces").links.any { it.url == "https://rhosgfx.itch.io/vector-chess-pieces" })
    }

    @Test
    fun `both sounds are credited, with the pack`() {
        assertEquals(2, content.sounds.size)
        val text = content.sounds.joinToString("\n") { it.text() }
        assertTrue("Piece Placement" in text)
        assertTrue("Piece Capture" in text)
        assertTrue("el_boss" in text)
        assertTrue("https://freesound.org/people/el_boss/packs/30764/" in text)
        assertTrue(content.sounds.all { it.licenseFile == "licenses/CC0-1.0.txt" })
    }

    @Test
    fun `stockfish is named with its copyright, licence and source`() {
        val stockfish = content.engine.single()
        assertEquals("Stockfish 19", stockfish.title)
        assertTrue("Copyright (C) 2004-2026 The Stockfish developers" in stockfish.lines)
        assertTrue("version 3 or later" in stockfish.licenseName)
        assertEquals("licenses/GPL-3.0.txt", stockfish.licenseFile)
        assertTrue(stockfish.links.any { it.url == "https://github.com/official-stockfish/Stockfish/tree/sf_19" })
    }

    @Test
    fun `the puzzles and the libraries are listed`() {
        assertTrue("CC0" in content.puzzles.single().text())
        val libraries = content.libraries.joinToString("\n") { it.text() }
        for (name in listOf("chesslib", "Apache Commons Lang", "AndroidSVG", "AndroidX", "Compose", "Kotlin")) {
            assertTrue(name in libraries, name)
        }
        assertTrue(content.libraries.all { it.licenseFile == "licenses/Apache-2.0.txt" })
    }

    @Test
    fun `every licence named has its full text in the assets`() {
        val named = content.licenses.map { it.file }.toSet()
        assertEquals(AboutData.LicenseFiles.map { it.file }.toSet(), named)
        for (file in named) {
            val text = File(assets, file)
            assertTrue(text.isFile && text.length() > 500, "$file is missing")
        }
        assertEquals(named, File(assets, "licenses").list()!!.map { "licenses/$it" }.toSet())
    }

    @Test
    fun `the GPLv3 text is the FSF's, unchanged`() {
        val bytes = File(assets, "licenses/GPL-3.0.txt").readBytes()
        val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        assertEquals("3972dc9744f6499f0f9b2dbf76696f2ae7ad8af9b23dde66d6af86c9dfb36986", sha)
    }

    @Test
    fun `the app's own licence is the GPL, version 3 or later, with its copyright and source`() {
        val license = AboutData.AppLicense
        assertEquals("GNU General Public License, version 3 or later", license.NAME)
        assertEquals("Copyright (C) 2026 Osu87", license.COPYRIGHT)
        assertEquals("https://github.com/Osu87/Chess-puzzle-app", license.SOURCE_URL)
        assertEquals("licenses/GPL-3.0.txt", license.FILE)
        assertTrue(license.FILE in AboutData.LicenseFiles.map { it.file })
        assertTrue(File(assets, license.FILE).isFile)
    }

    @Test
    fun `the repository's LICENSE is the GPLv3 text shipped in the app`() {
        assertTrue(File("../LICENSE").readBytes().contentEquals(File(assets, AboutData.AppLicense.FILE).readBytes()))
    }

    @Test
    fun `links show without their scheme`() {
        assertEquals("rhosgfx.itch.io/vector-chess-pieces", AboutData.linkLabel("https://rhosgfx.itch.io/vector-chess-pieces"))
        assertEquals("example.org", AboutData.linkLabel("http://www.example.org/"))
        assertEquals("MIT License", AboutData.licenseName("licenses/MIT.txt"))
        assertEquals("Other.txt", AboutData.licenseName("licenses/Other.txt"))
    }
}

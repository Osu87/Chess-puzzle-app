package io.github.osu87.chesspuzzles.ui.about

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.osu87.chesspuzzles.ui.board.PieceSetCatalog
import io.github.osu87.chesspuzzles.ui.theme.ChessPuzzlesTheme
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The About screen, read from the real index files on the device, and the licence texts. */
@RunWith(AndroidJUnit4::class)
class AboutScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val opened = ArrayList<String>()

    private fun showAbout() {
        rule.setContent { ChessPuzzlesTheme { AboutScreen(versionName = "9.9.9", onLicense = { opened += it }) } }
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Stockfish 19").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun shown(text: String, substring: Boolean = false): SemanticsNodeInteraction =
        rule.onAllNodesWithText(text, substring = substring).onFirst().performScrollTo()

    @Test
    fun everyPieceSetTheSoundsAndStockfishAreListed() {
        showAbout()
        shown("Version 9.9.9")
        val catalog = runBlocking { PieceSetCatalog.load(context) }
        assertEquals(5, catalog.sets.size)
        for (set in catalog.sets) {
            shown("${set.name} pieces")
            shown(set.credit)
        }
        // Maurizio Monge (fantasy and celtic) asks for credit; RhosGFX for a link.
        assertEquals(2, rule.onAllNodesWithText("By Maurizio Monge").fetchSemanticsNodes().size)
        shown("rhosgfx.itch.io/vector-chess-pieces")
        shown("By Colin M.L. Burnett")
        shown("Copyright 2015 Alexis Luengas")

        shown("Piece Placement", substring = true)
        shown("Piece Capture", substring = true)
        shown("By el_boss")

        shown("Copyright (C) 2004-2026 The Stockfish developers")
        shown("Licence: GNU General Public License, version 3 or later")
        shown("Source: github.com/official-stockfish/Stockfish/tree/sf_19")

        shown("Lichess puzzle database")
        for (library in listOf("chesslib", "Apache Commons Lang", "AndroidSVG", "AndroidX and Jetpack Compose")) shown(library)
    }

    @Test
    fun theAppsOwnLicenceIsShownAndOpens() {
        showAbout()
        shown("This app's licence")
        shown(AboutData.AppLicense.COPYRIGHT)
        shown("Chess Puzzles is free software", substring = true)
        shown(AboutData.AppLicense.NAME, substring = true)
        shown("no warranty", substring = true)
        shown("Source: github.com/Osu87/Chess-puzzle-app")
        rule.onNodeWithTag(AboutTestTags.AppLicenseOpen).performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf("licenses/GPL-3.0.txt"), opened)
    }

    @Test
    fun eachLicenceButtonOpensItsText() {
        showAbout()
        for (license in AboutData.LicenseFiles) {
            rule.onNodeWithTag(AboutTestTags.license(license.file)).performScrollTo().performClick()
        }
        rule.waitForIdle()
        assertEquals(AboutData.LicenseFiles.map { it.file }, opened)
    }

    @Test
    fun theLicenceTextsAreShownInFull() {
        var file by mutableStateOf(AboutData.LicenseFiles.first().file)
        rule.setContent { ChessPuzzlesTheme { LicenseScreen(file) } }
        val firstLines = mapOf(
            "licenses/GPL-3.0.txt" to "Version 3, 29 June 2007",
            "licenses/GPL-2.0.txt" to "Version 2, June 1991",
            "licenses/Apache-2.0.txt" to "Version 2.0, January 2004",
            "licenses/MIT.txt" to "Copyright (c) Maurizio Monge",
            "licenses/CC0-1.0.txt" to "CC0 1.0 Universal",
        )
        assertEquals(AboutData.LicenseFiles.map { it.file }.toSet(), firstLines.keys)
        for ((path, expected) in firstLines) {
            rule.runOnUiThread { file = path }
            val full = context.assets.open(path).bufferedReader().use { it.readText() }
            rule.waitUntil(5_000) { textShown() == full }
            assertTrue(expected in textShown(), path)
            rule.onNodeWithText(AboutData.licenseName(path)).assertExists()
        }
    }

    private fun textShown(): String =
        rule.onNodeWithTag(AboutTestTags.LicenseText).fetchSemanticsNode().config
            .getOrNull(SemanticsProperties.Text).orEmpty().joinToString("") { it.text }

    private fun SemanticsNodeInteraction.assertExists() {
        fetchSemanticsNode()
    }
}

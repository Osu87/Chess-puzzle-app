package io.github.osu87.chesspuzzles.ui.settings

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.osu87.chesspuzzles.MainActivity
import io.github.osu87.chesspuzzles.appContainer
import io.github.osu87.chesspuzzles.data.settings.AccentColor
import io.github.osu87.chesspuzzles.data.settings.ArrowGesture
import io.github.osu87.chesspuzzles.data.settings.BoardPlacement
import io.github.osu87.chesspuzzles.data.settings.ThemeMode
import io.github.osu87.chesspuzzles.ui.about.AboutTestTags
import io.github.osu87.chesspuzzles.ui.board.BoardTheme
import io.github.osu87.chesspuzzles.ui.board.SvgPieceStore
import io.github.osu87.chesspuzzles.ui.home.HomeTestTags
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The Settings screen in the running app: its preview board, what it saves, and what survives. */
@RunWith(AndroidJUnit4::class)
class SettingsInAppTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val container get() = rule.activity.appContainer
    private val pixels = BoardPixels(rule)

    @After
    fun backToDefaults() {
        runBlocking { container.settings.resetAll() }
    }

    private fun current() = runBlocking { container.settings.settings.first() }

    private fun waitForTag(tag: String, timeout: Long = 60_000) =
        rule.waitUntil(timeout) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    private fun openSettings() {
        // Start from the defaults, whatever an earlier run or a person left on the device.
        runBlocking { container.settings.resetAll() }
        waitForTag(HomeTestTags.Play)
        rule.waitForIdle()
        rule.onNodeWithTag(HomeTestTags.Settings).performScrollTo().performClick()
        waitForTag(SettingsTestTags.Preview)
        settle()
    }

    private fun settle() {
        rule.waitForIdle()
        rule.waitUntil(10_000) { SvgPieceStore.isIdle }
        rule.waitForIdle()
    }

    private fun tap(tag: String) {
        rule.onNodeWithTag(tag).performScrollTo().performClick()
        settle()
    }

    @Test
    fun choosingAThemeOrPieceSetChangesThePreviewAtOnceAndIsSaved() {
        openSettings()
        // The preview shows 1. e4 e5 2. Bc4 Nc6 3. Qh5 Nf6 4. Qxf7+: a6 (light) and b6 (dark) are empty.
        assertTrue(pixels.middleOf("a6").near(BoardTheme.Brown.lightSquare))

        rule.onNodeWithTag(SettingsTestTags.boardTheme("blue")).performScrollTo().performClick()
        // Scroll the preview back into view to read it.
        rule.onNodeWithTag(SettingsTestTags.Preview).performScrollTo()
        settle()
        assertTrue(pixels.middleOf("a6").near(BoardTheme.Blue.lightSquare), "a6 is ${pixels.middleOf("a6")}")
        assertTrue(pixels.middleOf("b6").near(BoardTheme.Blue.darkSquare))
        rule.onNodeWithTag(SettingsTestTags.boardTheme("blue")).assertIsSelected()
        rule.waitUntil(5_000) { current().boardThemeId == "blue" }

        rule.onNodeWithTag(SettingsTestTags.Preview).performScrollTo()
        val king = pixels.square("e1").toList()
        tap(SettingsTestTags.pieceSet("fantasy"))
        rule.onNodeWithTag(SettingsTestTags.Preview).performScrollTo()
        settle()
        assertFalse(pixels.square("e1").toList() == king, "The king did not change")
        rule.onNodeWithTag(SettingsTestTags.pieceSet("fantasy")).assertIsSelected()
        rule.waitUntil(5_000) { current().pieceSetId == "fantasy" }
    }

    @Test
    fun everySettingIsKeptWhenTheActivityIsMadeAgain() {
        openSettings()
        tap(SettingsTestTags.boardTheme("wood"))
        tap(SettingsTestTags.pieceSet("celtic"))
        tap(SettingsTestTags.Coordinates)
        tap(SettingsTestTags.boardPosition(BoardPlacement.Bottom))
        tap(SettingsTestTags.arrowGesture(ArrowGesture.DoubleTap))
        tap(SettingsTestTags.mode(ThemeMode.Dark))
        tap(SettingsTestTags.accent(AccentColor.Purple))
        tap(SettingsTestTags.Sounds)
        tap(SettingsTestTags.Vibration)
        rule.waitUntil(5_000) { current().vibration }

        rule.activityRule.scenario.recreate()
        // Recreating keeps the screen that was open: Settings.
        waitForTag(SettingsTestTags.Preview)
        settle()

        val settings = current()
        assertEquals("wood", settings.boardThemeId)
        assertEquals("celtic", settings.pieceSetId)
        assertEquals(false, settings.showCoordinates)
        assertEquals(BoardPlacement.Bottom, settings.boardPlacement)
        assertEquals(ArrowGesture.DoubleTap, settings.arrowGesture)
        assertEquals(ThemeMode.Dark, settings.themeMode)
        assertEquals(AccentColor.Purple, settings.accent)
        assertEquals(true, settings.sounds)
        assertEquals(true, settings.vibration)

        rule.onNodeWithTag(SettingsTestTags.boardTheme("wood")).performScrollTo().assertIsSelected()
        rule.onNodeWithTag(SettingsTestTags.pieceSet("celtic")).performScrollTo().assertIsSelected()
        rule.onNodeWithTag(SettingsTestTags.Coordinates).performScrollTo().assertIsOff()
        rule.onNodeWithTag(SettingsTestTags.boardPosition(BoardPlacement.Bottom)).performScrollTo().assertIsSelected()
        rule.onNodeWithTag(SettingsTestTags.arrowGesture(ArrowGesture.DoubleTap)).performScrollTo().assertIsSelected()
        rule.onNodeWithTag(SettingsTestTags.mode(ThemeMode.Dark)).performScrollTo().assertIsSelected()
        rule.onNodeWithTag(SettingsTestTags.accent(AccentColor.Purple)).performScrollTo().assertIsSelected()
        rule.onNodeWithTag(SettingsTestTags.Sounds).performScrollTo().assertIsOn()
        rule.onNodeWithTag(SettingsTestTags.Vibration).performScrollTo().assertIsOn()

        // The app is dark: the screen behind the settings is a dark colour.
        val screen = rule.onRoot().captureToImage().asAndroidBitmap()
        val corner = Color(screen.getPixel(screen.width - 4, screen.height / 2))
        assertTrue(0.2126f * corner.red + 0.7152f * corner.green + 0.0722f * corner.blue < 0.3f, "background is $corner")
    }

    @Test
    fun aboutListsTheLicencesAndOpensTheirTexts() {
        openSettings()
        tap(SettingsTestTags.About)
        waitForTag(AboutTestTags.license("licenses/GPL-3.0.txt"), 10_000)
        tap(AboutTestTags.license("licenses/GPL-3.0.txt"))
        waitForTag(AboutTestTags.LicenseText, 10_000)
        rule.waitUntil(5_000) {
            rule.onAllNodesWithTag(AboutTestTags.LicenseText).fetchSemanticsNodes().any { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { "Version 3, 29 June 2007" in it.text }
            }
        }
    }
}

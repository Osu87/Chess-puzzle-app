package io.github.osu87.chesspuzzles.ui.packs

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assert
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.osu87.chesspuzzles.BuildConfig
import io.github.osu87.chesspuzzles.MainActivity
import io.github.osu87.chesspuzzles.R
import io.github.osu87.chesspuzzles.appContainer
import io.github.osu87.chesspuzzles.data.packs.IndexState
import io.github.osu87.chesspuzzles.data.packs.PackMessage
import io.github.osu87.chesspuzzles.data.packs.TestPacks
import io.github.osu87.chesspuzzles.data.packs.TinyHttpServer
import io.github.osu87.chesspuzzles.ui.home.HomeTestTags
import io.github.osu87.chesspuzzles.ui.settings.SettingsTestTags
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Packs screen in the whole app: Settings > Puzzle packs with no pack source, and with the
 * debug test address pointing at a tiny server inside the test: the list, downloading a pack,
 * its puzzles being in the app's puzzle database, and deleting it; and that the network is used
 * only once the Packs screen opens.
 *
 * The built-in pack source is replaced with none for each test (and put back afterward), so no
 * test depends on it or reaches the real host.
 */
@RunWith(AndroidJUnit4::class)
class PacksInAppTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val container get() = rule.activity.appContainer
    private lateinit var server: TinyHttpServer

    private fun waitForTag(tag: String, timeout: Long = 30_000) =
        rule.waitUntil(timeout) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    @Before
    fun setUp() {
        server = TinyHttpServer()
        container.packSource.replaceBuiltInForTest("")
    }

    @After
    fun tearDown() = runBlocking {
        container.packSource.setTestAddress("")
        for (pack in container.packs.state.value.installed) {
            if (pack.id.startsWith("test-")) container.packs.delete(pack.id)
        }
        container.packs.state.first { state -> state.installed.none { it.id.startsWith("test-") } }
        container.packs.dismissMessage()
        container.packSource.replaceBuiltInForTest(BuildConfig.PACK_INDEX_URL)
        server.close()
    }

    private fun openPacks() {
        waitForTag(HomeTestTags.Play, 60_000)
        rule.waitForIdle()
        rule.onNodeWithTag(HomeTestTags.Settings).performClick()
        waitForTag(SettingsTestTags.Packs)
        rule.onNodeWithTag(SettingsTestTags.Packs).performScrollTo().performClick()
        waitForTag(PacksTestTags.Screen)
    }

    @Test
    fun withNoPackSourceTheScreenSaysSo() {
        runBlocking { container.packSource.setTestAddress("") }
        openPacks()
        waitForTag(PacksTestTags.NoSource)
        rule.onNodeWithTag(PacksTestTags.NoSource).assertIsDisplayed()
        assertEquals(0, server.requests.get())
    }

    @Test
    fun theNetworkIsUsedOnlyWhenThePacksScreenOpens() {
        server.files["packs.json"] = TestPacks.index().toByteArray()
        runBlocking { container.packSource.setTestAddress(server.url("packs.json")) }
        // The app starting again (a pack source is set) and going about Home and Settings: no request.
        rule.activityRule.scenario.recreate()
        waitForTag(HomeTestTags.Play, 60_000)
        rule.onNodeWithTag(HomeTestTags.Settings).performClick()
        waitForTag(SettingsTestTags.Packs)
        Thread.sleep(2_000)
        rule.waitForIdle()
        assertEquals(0, server.requests.get())

        // Opening the Packs screen reads the index: one request.
        rule.onNodeWithTag(SettingsTestTags.Packs).performScrollTo().performClick()
        waitForTag(PacksTestTags.Screen)
        rule.waitUntil(10_000) { container.packs.state.value.index is IndexState.Loaded }
        assertEquals(1, server.requests.get())
    }

    @Test
    fun aPackDownloadsFromTheTestAddressAndCanBeDeleted() {
        val scratch = File(rule.activity.cacheDir, "packs-in-app-test")
        val pack = TestPacks.build(scratch, "test-ui", count = 12)
        scratch.deleteRecursively()
        server.files["packs.json"] = TestPacks.index(pack.entryJson()).toByteArray()
        server.files["test-ui.sqlite.gz"] = pack.gzipped
        runBlocking { container.packSource.setTestAddress(server.url("packs.json")) }

        openPacks()
        waitForTag(PacksTestTags.download("test-ui"))
        rule.onNodeWithTag(PacksTestTags.status("test-ui"))
            .assert(hasText(rule.activity.getString(R.string.packs_state_available)))
        rule.onNodeWithTag(PacksTestTags.download("test-ui")).performScrollTo().performClick()
        waitForTag(PacksTestTags.Message)
        assertIs<PackMessage.Installed>(container.packs.state.value.message)
        rule.onNodeWithTag(PacksTestTags.MessageOk).performClick()
        rule.onNodeWithTag(PacksTestTags.status("test-ui"))
            .assert(hasText(rule.activity.getString(R.string.packs_state_installed)))

        // The pack's puzzles are in the app's puzzle database now.
        val db = runBlocking { container.puzzleDatabase.database() }
        assertTrue(pack.puzzleIds.all { db.puzzle(it) != null })
        assertTrue(db.allIds(1450..1550, null).containsAll(pack.puzzleIds))

        rule.onNodeWithTag(PacksTestTags.delete("test-ui")).performScrollTo().performClick()
        rule.onNodeWithTag(PacksTestTags.DeleteConfirm).performClick()
        waitForTag(PacksTestTags.Message)
        assertIs<PackMessage.Deleted>(container.packs.state.value.message)
        rule.onNodeWithTag(PacksTestTags.MessageOk).performClick()
        rule.onNodeWithTag(PacksTestTags.status("test-ui"))
            .assert(hasText(rule.activity.getString(R.string.packs_state_available)))
        assertTrue(pack.puzzleIds.none { db.puzzle(it) != null })
    }
}

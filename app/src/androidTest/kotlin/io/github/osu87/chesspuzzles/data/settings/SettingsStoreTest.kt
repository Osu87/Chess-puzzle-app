package io.github.osu87.chesspuzzles.data.settings

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.osu87.chesspuzzles.ui.board.BoardThemes
import io.github.osu87.chesspuzzles.ui.board.PieceSetCatalog
import java.io.File
import kotlin.test.assertEquals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/** The settings kept in a DataStore file on the device, read back by a fresh repository. */
@RunWith(AndroidJUnit4::class)
class SettingsStoreTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val file = File(context.filesDir, "datastore/settings-store-test.preferences_pb")

    @After
    fun deleteFile() {
        file.delete()
    }

    private fun <T> withRepository(block: suspend (SettingsRepository) -> T): T {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
            return runBlocking { block(SettingsRepository(store, BoardThemes.ids, PieceSetCatalog.SHIPPED_IDS.toSet())) }
        } finally {
            // Only one DataStore may be open on a file: close this one before the next.
            scope.cancel()
            Thread.sleep(100)
        }
    }

    @Test
    fun aFreshRepositoryOnTheSameFileReadsWhatWasSaved() {
        file.delete()
        val wanted = Settings(
            showCoordinates = false,
            animatePieces = false,
            reviewsEnabled = false,
            boardThemeId = "teal",
            pieceSetId = "rhosgfx",
            themeMode = ThemeMode.Light,
            accent = AccentColor.Orange,
            dynamicColor = true,
            sounds = true,
            vibration = true,
            graphAxis = GraphAxis.Dates,
        )
        withRepository { repository ->
            assertEquals(Settings(), repository.settings.first())
            repository.apply(SettingChange.ShowCoordinates(false))
            repository.apply(SettingChange.AnimatePieces(false))
            repository.apply(SettingChange.ReviewsEnabled(false))
            repository.apply(SettingChange.BoardTheme("teal"))
            repository.apply(SettingChange.PieceSet("rhosgfx"))
            repository.apply(SettingChange.Mode(ThemeMode.Light))
            repository.apply(SettingChange.Accent(AccentColor.Orange))
            repository.apply(SettingChange.DynamicColor(true))
            repository.apply(SettingChange.Sounds(true))
            repository.apply(SettingChange.Vibration(true))
            repository.apply(SettingChange.RatingGraphAxis(GraphAxis.Dates))
            assertEquals(wanted, repository.settings.first())
        }
        assertEquals(wanted, withRepository { it.settings.first() })
    }
}

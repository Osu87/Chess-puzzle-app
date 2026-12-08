package io.github.osu87.chesspuzzles.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** The player's settings. The defaults are the owner's decisions in TODO.md. */
data class Settings(
    /** Letters and numbers along the board's edges. **Decided**: shown by default. */
    val showCoordinates: Boolean = true,
    /** Pieces slide to their squares. **Decided**: on by default. */
    val animatePieces: Boolean = true,
    /**
     * Failed puzzles come back on the review list. **Proposed**: on by default. While it's off no
     * review puzzle, button, count or list appears; failed puzzles are still recorded.
     */
    val reviewsEnabled: Boolean = true,
)

/** Keeps [Settings] in DataStore Preferences. A change shows in [settings] at once. */
class SettingsRepository(private val store: DataStore<Preferences>) {

    val settings: Flow<Settings> = store.data.map { prefs ->
        Settings(
            showCoordinates = prefs[SHOW_COORDINATES] ?: DEFAULTS.showCoordinates,
            animatePieces = prefs[ANIMATE_PIECES] ?: DEFAULTS.animatePieces,
            reviewsEnabled = prefs[REVIEWS_ENABLED] ?: DEFAULTS.reviewsEnabled,
        )
    }

    suspend fun setShowCoordinates(show: Boolean) {
        store.edit { it[SHOW_COORDINATES] = show }
    }

    suspend fun setAnimatePieces(animate: Boolean) {
        store.edit { it[ANIMATE_PIECES] = animate }
    }

    suspend fun setReviewsEnabled(enabled: Boolean) {
        store.edit { it[REVIEWS_ENABLED] = enabled }
    }

    companion object {
        val DEFAULTS = Settings()
        private val SHOW_COORDINATES = booleanPreferencesKey("show_coordinates")
        private val ANIMATE_PIECES = booleanPreferencesKey("animate_pieces")
        private val REVIEWS_ENABLED = booleanPreferencesKey("reviews_enabled")
    }
}

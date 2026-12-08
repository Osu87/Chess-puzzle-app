package io.github.osu87.chesspuzzles.data.packs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Where the pack index (`packs.json`) is: one address fixed when the app is built
 * (`BuildConfig.PACK_INDEX_URL`, empty until the owner chooses where the packs are hosted), and in
 * debug builds a test address the developer may enter on the Packs screen, which wins while it
 * is set.
 *
 * The test address is kept in its own small DataStore file, which is neither in Auto Backup (the
 * backup rules list only the settings file) nor in the export file.
 *
 * @param store Null in release builds: there is no test address there.
 */
class PackSource(
    private val builtIn: String,
    private val store: DataStore<Preferences>?,
) {
    /** The debug test address ("" if none), or null in release builds. */
    val testAddress: Flow<String>? = store?.data?.map { it[TEST_ADDRESS].orEmpty() }

    /** The address to use now: "" when no pack source is set up. */
    suspend fun current(): String {
        val test = testAddress?.first().orEmpty().trim()
        return test.ifEmpty { builtIn.trim() }
    }

    /** Debug builds: sets the test address ("" to use the built-in one again). Ignored in release builds. */
    suspend fun setTestAddress(address: String) {
        store?.edit { if (address.isBlank()) it.remove(TEST_ADDRESS) else it[TEST_ADDRESS] = address.trim() }
    }

    private companion object {
        val TEST_ADDRESS = stringPreferencesKey("test_pack_index_url")
    }
}

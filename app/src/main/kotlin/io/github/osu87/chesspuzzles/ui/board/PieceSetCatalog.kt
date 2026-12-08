package io.github.osu87.chesspuzzles.ui.board

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The SVG piece sets shipped with the app, as listed in `assets/pieces/index.json`.
 *
 * @property defaultSet the [PieceSetInfo.id] of the set to use until the player picks one
 * @property sets the sets, in the order to offer them in
 */
@Immutable
@Serializable
data class PieceSetCatalog(val defaultSet: String, val sets: List<PieceSetInfo>) {

    companion object {

        /** Where the catalog is, among the app's assets. */
        const val ASSET_PATH = "pieces/index.json"

        /**
         * The ids of the sets in `index.json`, in its order, known without reading it (the settings
         * need them at once). A unit test checks that they match the file.
         */
        val SHIPPED_IDS: List<String> = listOf("cburnett", "chessnut", "rhosgfx", "fantasy", "celtic")

        /** Reads the catalog from the app's assets, off the main thread. */
        suspend fun load(context: Context): PieceSetCatalog = withContext(Dispatchers.IO) {
            parse(context.assets.open(ASSET_PATH).bufferedReader().use { it.readText() })
        }

        /** Reads the catalog from the text of `index.json`. Fields this class does not have are skipped. */
        fun parse(json: String): PieceSetCatalog = Format.decodeFromString(serializer(), json)

        private val Format = Json { ignoreUnknownKeys = true }
    }
}

/**
 * One SVG piece set.
 *
 * @property id the name of its folder under `assets/pieces`
 * @property name the name to show to the player
 * @property credit the line its licence asks to be shown, for an About screen
 */
@Immutable
@Serializable
data class PieceSetInfo(val id: String, val name: String, val credit: String) {

    /** The set itself, to give to the board. */
    val pieceSet: PieceSet get() = SvgPieceSet(id)
}

package io.github.osu87.chesspuzzles.ui.about

import android.content.Context
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/*
 * What the About screen lists: the app's own licence ([AboutData.AppLicense]), then the puzzles,
 * the engine, the piece sets and sounds (read from their index files in the assets, so the
 * credits always match what is shipped), and the libraries.
 */

/** A web page to open in the browser. */
@Immutable
data class AboutLink(val label: String, val url: String)

/**
 * One thing the app contains or uses, and its licence.
 *
 * @property title what it is
 * @property lines who made it, its copyright and the credit it asks for, one line each
 * @property licenseName the licence's name
 * @property licenseFile its full text, among the app's assets (`licenses/...`)
 * @property links where it comes from
 */
@Immutable
data class AboutCredit(
    val title: String,
    val lines: List<String>,
    val licenseName: String,
    val licenseFile: String,
    val links: List<AboutLink>,
)

/** The full licence texts in `assets/licenses`, with the names to show for them. */
@Immutable
data class LicenseText(val file: String, val name: String)

/** The About screen's content, grouped as it is shown. */
@Immutable
data class AboutContent(
    val puzzles: List<AboutCredit>,
    val engine: List<AboutCredit>,
    val pieceSets: List<AboutCredit>,
    val sounds: List<AboutCredit>,
    val libraries: List<AboutCredit>,
) {
    /** Every licence named on the screen, each once, in the order first named. */
    val licenses: List<LicenseText>
        get() = (puzzles + engine + pieceSets + sounds + libraries)
            .distinctBy { it.licenseFile }
            .map { LicenseText(it.licenseFile, it.licenseName) }
}

object AboutData {

    /**
     * The app's own licence. **Decided (2026-12-09)** by the owner: the GNU GPL, version 3 or any
     * later version (SPDX `GPL-3.0-or-later`). The copyright line and the source address are
     * **Proposed** defaults the owner has not confirmed (TODO.md, v0.5.0). Each value is kept only
     * here, so changing one is a single edit.
     */
    object AppLicense {
        /** The licence's name as the About screen states it (`GPL-3.0-or-later`). */
        const val NAME = "GNU General Public License, version 3 or later"
        const val COPYRIGHT = "Copyright (C) 2026 Osu87"
        /** Where the source is. The repository is private today (see CLAUDE.md). */
        const val SOURCE_URL = "https://github.com/Osu87/Chess-puzzle-app"
        /** The full text, the same file as the repository's `LICENSE`. */
        const val FILE = "licenses/GPL-3.0.txt"
    }

    const val PIECES_INDEX = "pieces/index.json"
    const val SOUNDS_INDEX = "sounds/index.json"

    /** The licence texts shipped in `assets/licenses`, by file. */
    val LicenseFiles: List<LicenseText> = listOf(
        LicenseText("licenses/GPL-3.0.txt", "GNU General Public License, version 3"),
        LicenseText("licenses/GPL-2.0.txt", "GNU General Public License, version 2"),
        LicenseText("licenses/Apache-2.0.txt", "Apache License, Version 2.0"),
        LicenseText("licenses/MIT.txt", "MIT License"),
        LicenseText("licenses/CC0-1.0.txt", "Creative Commons CC0 1.0 Universal"),
    )

    /** The name to show for the licence text [file], or the file's own name. */
    fun licenseName(file: String): String =
        LicenseFiles.firstOrNull { it.file == file }?.name ?: file.substringAfterLast('/')

    /** Reads the index files from the app's assets, off the main thread. */
    suspend fun load(context: Context): AboutContent = withContext(Dispatchers.IO) {
        val assets = context.applicationContext.assets
        fun read(path: String) = assets.open(path).bufferedReader().use { it.readText() }
        build(piecesJson = read(PIECES_INDEX), soundsJson = read(SOUNDS_INDEX))
    }

    /** The content, from the text of `pieces/index.json` and `sounds/index.json`. */
    fun build(piecesJson: String, soundsJson: String): AboutContent = AboutContent(
        puzzles = listOf(Puzzles),
        engine = listOf(Stockfish),
        pieceSets = pieceSets(piecesJson),
        sounds = sounds(soundsJson),
        libraries = Libraries,
    )

    fun pieceSets(json: String): List<AboutCredit> = Format.decodeFromString(PiecesIndex.serializer(), json).sets.map { set ->
        AboutCredit(
            title = "${set.name} pieces",
            lines = listOfNotNull("By ${set.author}", set.copyright, set.credit),
            licenseName = set.licenseName,
            licenseFile = set.licenseFile,
            links = listOf(AboutLink(linkLabel(set.sourceUrl), set.sourceUrl)),
        )
    }

    fun sounds(json: String): List<AboutCredit> {
        val index = Format.decodeFromString(SoundsIndex.serializer(), json)
        return index.sounds.map { sound ->
            AboutCredit(
                title = "${sound.title} (${sound.use.replaceFirstChar { it.lowercase() }})",
                lines = listOfNotNull("By ${sound.author}", sound.copyright, sound.credit),
                licenseName = sound.licenseName,
                licenseFile = sound.licenseFile,
                links = listOfNotNull(
                    AboutLink(linkLabel(sound.sourceUrl), sound.sourceUrl),
                    index.source?.packUrl?.let { AboutLink("The pack: ${index.source.pack ?: linkLabel(it)}", it) },
                ),
            )
        }
    }

    /** A link's text: the address without "https://" and "www.", and without a final slash. */
    fun linkLabel(url: String): String = url.removePrefix("https://").removePrefix("http://").removePrefix("www.").removeSuffix("/")

    val Puzzles = AboutCredit(
        title = "Lichess puzzle database",
        lines = listOf(
            "The puzzles come from the Lichess open database (lichess.org), released into the public domain under Creative Commons CC0.",
        ),
        licenseName = "Creative Commons CC0 1.0 Universal",
        licenseFile = "licenses/CC0-1.0.txt",
        links = listOf(AboutLink("database.lichess.org", "https://database.lichess.org/#puzzles")),
    )

    const val STOCKFISH_SOURCE = "https://github.com/official-stockfish/Stockfish/tree/sf_19"

    val Stockfish = AboutCredit(
        title = "Stockfish 19",
        lines = listOf(
            "Copyright (C) 2004-2026 The Stockfish developers",
            "Licensed under the GNU General Public License, version 3 or later. The app runs Stockfish " +
                "unchanged, built from the source below with its network nn-1a298aa575a0.nnue built in.",
        ),
        licenseName = "GNU General Public License, version 3 or later",
        licenseFile = "licenses/GPL-3.0.txt",
        links = listOf(AboutLink("Source: ${linkLabel(STOCKFISH_SOURCE)}", STOCKFISH_SOURCE)),
    )

    private const val APACHE_NAME = "Apache License, Version 2.0"
    private const val APACHE_FILE = "licenses/Apache-2.0.txt"

    val Libraries: List<AboutCredit> = listOf(
        AboutCredit(
            title = "chesslib",
            lines = listOf("Chess rules. By bhlangonijr (github.com/bhlangonijr)."),
            licenseName = APACHE_NAME,
            licenseFile = APACHE_FILE,
            links = listOf(AboutLink("github.com/bhlangonijr/chesslib", "https://github.com/bhlangonijr/chesslib")),
        ),
        AboutCredit(
            title = "Apache Commons Lang",
            lines = listOf(
                "Copyright 2001-2025 The Apache Software Foundation",
                "This product includes software developed at The Apache Software Foundation (https://www.apache.org/).",
            ),
            licenseName = APACHE_NAME,
            licenseFile = APACHE_FILE,
            links = listOf(AboutLink("commons.apache.org/proper/commons-lang", "https://commons.apache.org/proper/commons-lang/")),
        ),
        AboutCredit(
            title = "AndroidSVG",
            lines = listOf("Draws the piece sets. By Paul LeBeau."),
            licenseName = APACHE_NAME,
            licenseFile = APACHE_FILE,
            links = listOf(AboutLink("github.com/BigBadaboom/androidsvg", "https://github.com/BigBadaboom/androidsvg")),
        ),
        AboutCredit(
            title = "AndroidX and Jetpack Compose",
            lines = listOf("Including Room, DataStore and Navigation. By Google and the Android Open Source Project."),
            licenseName = APACHE_NAME,
            licenseFile = APACHE_FILE,
            links = listOf(AboutLink("developer.android.com/jetpack/androidx", "https://developer.android.com/jetpack/androidx")),
        ),
        AboutCredit(
            title = "Kotlin, kotlinx.coroutines and kotlinx.serialization",
            lines = listOf("By JetBrains and the Kotlin contributors."),
            licenseName = APACHE_NAME,
            licenseFile = APACHE_FILE,
            links = listOf(AboutLink("kotlinlang.org", "https://kotlinlang.org")),
        ),
    )

    private val Format = Json { ignoreUnknownKeys = true }

    @Serializable
    private class PiecesIndex(val sets: List<PieceSetEntry>)

    @Serializable
    private class PieceSetEntry(
        val name: String,
        val author: String,
        val copyright: String? = null,
        val licenseName: String,
        val licenseFile: String,
        val sourceUrl: String,
        val credit: String,
    )

    @Serializable
    private class SoundsIndex(val source: SoundsSource? = null, val sounds: List<SoundEntry>)

    @Serializable
    private class SoundsSource(val pack: String? = null, val packUrl: String? = null)

    @Serializable
    private class SoundEntry(
        val title: String,
        val use: String,
        val author: String,
        val copyright: String? = null,
        val licenseName: String,
        val licenseFile: String,
        val sourceUrl: String,
        val credit: String,
    )
}

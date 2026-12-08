package io.github.osu87.chesspuzzles.core.backup

/**
 * The outcome of reading one of the app's JSON files (a progress export, or the pack index in
 * `core.packs`). Reading never throws: every problem with the text is one of the [Failure]s.
 */
sealed interface DecodeResult<out T> {

    /**
     * The file was read.
     *
     * @property formatVersion The version the file was written in. Older versions are migrated
     *   on reading, so [value] is always in the current shape.
     */
    data class Success<out T>(val value: T, val formatVersion: Int) : DecodeResult<T>

    /** The file could not be used. [message] is a plain English sentence for logs or a dialog. */
    sealed interface Failure : DecodeResult<Nothing> {
        val message: String
    }

    /** The text is not this kind of file at all (another JSON file, a photo, an empty file...). */
    data class WrongFormat(val expectedFormat: String) : Failure {
        override val message: String
            get() = "This is not a $expectedFormat file."
    }

    /**
     * The file is this kind of file, but was written by a newer version of the app, in format
     * version [formatVersion]; this version reads up to [newestSupported].
     */
    data class NewerVersion(val formatVersion: Int, val newestSupported: Int) : Failure {
        override val message: String
            get() = "This file was made by a newer version of the app (format version $formatVersion; " +
                "this version reads up to $newestSupported). Update the app to load it."
    }

    /** The file is this kind of file but cannot be read; [problem] says what is wrong. */
    data class Damaged(val problem: String) : Failure {
        override val message: String
            get() = "The file is damaged: $problem"
    }
}

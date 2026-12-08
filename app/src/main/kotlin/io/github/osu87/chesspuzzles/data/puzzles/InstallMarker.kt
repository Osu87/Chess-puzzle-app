package io.github.osu87.chesspuzzles.data.puzzles

/**
 * What the app wrote down after copying the starter database out of its assets, so that the next
 * launch can tell whether the copy is still the shipped file.
 *
 * @property appStamp When the app was installed or last updated (`PackageInfo.lastUpdateTime`).
 *   The shipped file can only change when this does.
 * @property sha256 The SHA-256 of the copied file, in hex.
 * @property length The copied file's size in bytes.
 */
internal data class InstallMarker(val appStamp: Long, val sha256: String, val length: Long) {

    fun format(): String = "$FORMAT\n$appStamp\n$sha256\n$length\n"

    /** What to do on this launch. */
    enum class Action {
        /** The copy is the shipped file: use it. */
        USE_COPY,

        /** The app was updated: hash the shipped file and copy it only if it differs. */
        COMPARE_HASH,

        /** There is no usable copy: copy the shipped file. */
        COPY,
    }

    companion object {
        private const val FORMAT = "starter-db-1"

        /** The marker in [text], or null if it is missing or not one this version wrote. */
        fun parse(text: String?): InstallMarker? {
            val lines = text?.lines() ?: return null
            if (lines.size < 4 || lines[0] != FORMAT) return null
            val stamp = lines[1].toLongOrNull() ?: return null
            val hash = lines[2].takeIf { it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } } ?: return null
            val length = lines[3].toLongOrNull()?.takeIf { it > 0 } ?: return null
            return InstallMarker(stamp, hash, length)
        }

        /**
         * @param marker What the last copy wrote, or null.
         * @param appStamp The app's `lastUpdateTime` now.
         * @param copyLength The size of the copy on disk now, or null if there is none.
         */
        fun decide(marker: InstallMarker?, appStamp: Long, copyLength: Long?): Action = when {
            marker == null || copyLength == null || copyLength != marker.length -> Action.COPY
            marker.appStamp == appStamp -> Action.USE_COPY
            else -> Action.COMPARE_HASH
        }
    }
}

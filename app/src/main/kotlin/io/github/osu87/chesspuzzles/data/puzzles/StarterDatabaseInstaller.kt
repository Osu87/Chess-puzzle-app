package io.github.osu87.chesspuzzles.data.puzzles

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/**
 * Copies the starter database out of the app's assets into no-backup storage, where SQLite can open
 * it and Auto Backup never takes it. It copies on the first launch, and after an app update only if
 * the shipped file is different. Every other launch costs one small file read.
 *
 * Slow on a first launch (tens of megabytes): call [install] off the main thread.
 *
 * @param openAsset Opens the shipped file.
 * @param directory Where the copy goes: the app's no-backup folder in the app.
 * @param appStamp When the app was installed or last updated. The shipped file can only change
 *   when this does.
 */
class StarterDatabaseInstaller(
    private val openAsset: () -> InputStream,
    private val directory: File,
    private val appStamp: Long,
) {

    /** Where the copy is. */
    val databaseFile: File get() = File(directory, DATABASE_FILE)

    private val markerFile: File get() = File(directory, MARKER_FILE)

    /** What [install] did. */
    enum class Outcome {
        /** The copy was already the shipped file. */
        UNCHANGED,

        /** The app was updated but the shipped file is the same: nothing was copied. */
        SAME_FILE,

        /** The shipped file was copied. */
        COPIED,
    }

    /** Makes sure [databaseFile] is a copy of the shipped file. */
    fun install(): Outcome {
        directory.mkdirs()
        val marker = InstallMarker.parse(markerFile.takeIf { it.isFile }?.readText())
        val copyLength = databaseFile.takeIf { it.isFile }?.length()
        return when (InstallMarker.decide(marker, appStamp, copyLength)) {
            InstallMarker.Action.USE_COPY -> Outcome.UNCHANGED

            InstallMarker.Action.COMPARE_HASH -> {
                val shipped = openAsset().use { sha256(it) }
                if (marker != null && shipped == marker.sha256) {
                    writeMarker(marker.copy(appStamp = appStamp))
                    Outcome.SAME_FILE
                } else {
                    copy()
                    Outcome.COPIED
                }
            }

            InstallMarker.Action.COPY -> {
                copy()
                Outcome.COPIED
            }
        }
    }

    /** Copies the asset next to the old copy, then swaps it in, so a copy cut short is never used. */
    private fun copy() {
        markerFile.delete()
        val partial = File(directory, "$DATABASE_FILE.part")
        val digest = MessageDigest.getInstance("SHA-256")
        var length = 0L
        openAsset().use { input ->
            partial.outputStream().use { output ->
                val buffer = ByteArray(BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                    output.write(buffer, 0, read)
                    length += read
                }
                output.fd.sync()
            }
        }
        // A journal left by an older copy would belong to a different file.
        File(directory, "$DATABASE_FILE-journal").delete()
        if (!partial.renameTo(databaseFile)) {
            databaseFile.delete()
            check(partial.renameTo(databaseFile)) { "Could not move the puzzle database into place" }
        }
        writeMarker(InstallMarker(appStamp, digest.digest().toHex(), length))
    }

    private fun writeMarker(marker: InstallMarker) {
        val partial = File(directory, "$MARKER_FILE.part")
        partial.writeText(marker.format())
        if (!partial.renameTo(markerFile)) {
            markerFile.delete()
            partial.renameTo(markerFile)
        }
    }

    private fun sha256(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER_SIZE)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
        return digest.digest().toHex()
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it.toInt() and 0xff) }

    companion object {
        /** The file's name in `assets/`, and the copy's name. */
        const val DATABASE_FILE = "starter_puzzles.sqlite"

        private const val MARKER_FILE = "starter_puzzles.installed"
        private const val BUFFER_SIZE = 64 * 1024

        /** The installer for this app: the asset, copied into `noBackupFilesDir/puzzles`. */
        fun forApp(context: Context): StarterDatabaseInstaller {
            val app = context.applicationContext
            return StarterDatabaseInstaller(
                openAsset = { app.assets.open(DATABASE_FILE) },
                directory = File(app.noBackupFilesDir, "puzzles"),
                appStamp = lastUpdateTime(app),
            )
        }

        private fun lastUpdateTime(context: Context): Long {
            val manager = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                manager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                manager.getPackageInfo(context.packageName, 0)
            }
            return info.lastUpdateTime
        }
    }
}

package io.github.osu87.chesspuzzles.data.packs

import io.github.osu87.chesspuzzles.core.packs.InstalledPack
import java.io.File

/**
 * The folder of installed puzzle packs, `noBackupFilesDir/puzzles/packs/` in the app (beside the
 * starter set, so Auto Backup never takes them).
 *
 * An installed pack is one file, `<id>.<sha256>.sqlite`: its name says which pack it is and the
 * SHA-256 it was checked against, and its length is its size, so there is no separate record that
 * could disagree with it. A download is written to `<id>.part` and only renamed to its final name
 * once it has been unpacked and checked in full, so a half-written database is never in use. An
 * update is renamed in beside the old version, which is deleted afterward.
 *
 * Anything else in the folder is rubbish from a download that was cut short (or a crash between
 * the rename and deleting the old version), and [clean] removes it.
 */
class PackFiles(val directory: File) {

    /** One pack on the disk. */
    data class Installed(val id: String, val sha256: String, val file: File) {
        val size: Long get() = file.length()
        fun toInstalledPack() = InstalledPack(id, size, sha256)
    }

    /** Where pack [id] is downloaded to before it is checked. */
    fun partialFile(id: String): File = File(directory, "$id$PART_SUFFIX")

    /** The final name of pack [id] whose uncompressed file has [sha256]. */
    fun installedFile(id: String, sha256: String): File = File(directory, "$id.$sha256$SQLITE_SUFFIX")

    /**
     * The installed packs, by id. If a pack is there twice (the app stopped between installing an
     * update and deleting the old version), the newer file counts; [clean] deletes the other.
     */
    fun installed(): List<Installed> {
        val found = directory.listFiles().orEmpty().mapNotNull { parse(it) }
        return found.groupBy { it.id }.values
            .map { versions -> versions.maxWith(compareBy<Installed> { it.file.lastModified() }.thenBy { it.file.name }) }
            .sortedBy { it.id }
    }

    /** Pack [id], if installed. */
    fun installed(id: String): Installed? = installed().firstOrNull { it.id == id }

    /**
     * Deletes everything in the folder that is not an installed pack: partial downloads, older
     * versions of a pack, and any file this version doesn't know. Call it when no download is running.
     */
    fun clean() {
        directory.mkdirs()
        val keep = installed().mapTo(HashSet()) { it.file.name }
        for (file in directory.listFiles().orEmpty()) {
            if (file.name !in keep) file.deleteRecursively()
        }
    }

    /** Deletes pack [id], every version of it. */
    fun delete(id: String) {
        for (file in directory.listFiles().orEmpty()) {
            if (parse(file)?.id == id) file.delete()
        }
    }

    private fun parse(file: File): Installed? {
        if (!file.isFile) return null
        val match = NAME.matchEntire(file.name) ?: return null
        return Installed(match.groupValues[1], match.groupValues[2], file)
    }

    companion object {
        const val SQLITE_SUFFIX = ".sqlite"
        const val PART_SUFFIX = ".part"

        /** `<id>.<sha256>.sqlite`, with the id rule of `PackIndexFormat`. */
        private val NAME = Regex("([a-z0-9]+(?:-[a-z0-9]+)*)\\.([0-9a-f]{64})\\.sqlite")

        /** The folder in the app: `noBackupFilesDir/puzzles/packs`. */
        fun inNoBackupDir(noBackupFilesDir: File) = PackFiles(File(File(noBackupFilesDir, "puzzles"), "packs"))
    }
}

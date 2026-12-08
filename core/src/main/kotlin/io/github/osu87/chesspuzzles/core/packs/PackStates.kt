package io.github.osu87.chesspuzzles.core.packs

/** The puzzle database schema version this app reads; packs with a higher one need a newer app. */
const val SUPPORTED_PACK_SCHEMA_VERSION = 1

/**
 * A pack on the phone, as the app recorded it when installing.
 *
 * @property uncompressedSize Bytes of the installed database.
 * @property sha256 SHA-256 of the installed database (lower or upper case).
 */
data class InstalledPack(val id: String, val uncompressedSize: Long, val sha256: String)

/** What the packs screen shows for one pack. */
enum class PackState {
    /** Listed and not installed: can be downloaded. */
    AVAILABLE,

    /** Installed, and the index lists the same file (or a newer one this app can't use). */
    INSTALLED,

    /** Installed, and the index lists a different file under the same id: can be updated. */
    UPDATE_AVAILABLE,

    /** Listed, not installed, and its schema is newer than this app reads: update the app first. */
    NEEDS_NEWER_APP,

    /** Installed, but the index doesn't list it any more. It keeps working; it can be removed. */
    NO_LONGER_LISTED,
}

/**
 * One row of the packs screen.
 *
 * @property listed The index entry, null for [PackState.NO_LONGER_LISTED].
 * @property installed What is on the phone, null for [PackState.AVAILABLE] and [PackState.NEEDS_NEWER_APP].
 */
data class PackStatus(
    val id: String,
    val state: PackState,
    val listed: PackEntry?,
    val installed: InstalledPack?,
)

/**
 * The state of every pack, from the index and what is installed: first the index's packs in its
 * order, then installed packs the index no longer lists, by id. An installed pack is the listed
 * one if its size and SHA-256 both match; otherwise the listing is an update, unless its schema
 * is newer than [supportedSchemaVersion], in which case the installed pack stays [PackState.INSTALLED].
 *
 * Don't pass the built-in starter set in [installed]: it is not a pack.
 */
fun packStatuses(
    index: List<PackEntry>,
    installed: Collection<InstalledPack>,
    supportedSchemaVersion: Int = SUPPORTED_PACK_SCHEMA_VERSION,
): List<PackStatus> {
    val installedById = installed.associateBy { it.id }
    val listedIds = index.mapTo(HashSet()) { it.id }
    val listed = index.map { entry ->
        val mine = installedById[entry.id]
        val usable = entry.schemaVersion <= supportedSchemaVersion
        val state = when {
            mine == null -> if (usable) PackState.AVAILABLE else PackState.NEEDS_NEWER_APP
            mine.uncompressedSize == entry.uncompressedSize && mine.sha256.equals(entry.sha256, ignoreCase = true) ->
                PackState.INSTALLED
            usable -> PackState.UPDATE_AVAILABLE
            else -> PackState.INSTALLED
        }
        PackStatus(entry.id, state, entry, mine)
    }
    val gone = installed.filter { it.id !in listedIds }.sortedBy { it.id }
        .map { PackStatus(it.id, PackState.NO_LONGER_LISTED, null, it) }
    return listed + gone
}

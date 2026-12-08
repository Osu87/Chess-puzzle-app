package io.github.osu87.chesspuzzles.core.packs

import io.github.osu87.chesspuzzles.core.backup.DecodeResult
import io.github.osu87.chesspuzzles.core.backup.VersionedJsonFormat
import java.net.URI
import java.net.URISyntaxException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * One downloadable puzzle pack, as listed in the pack index.
 *
 * The pack file is a puzzle database with exactly the starter set's schema (CLAUDE.md, "Puzzle
 * data"; `meta.schema_version` = [schemaVersion]) whose `meta.pack_id` is [id], gzip-compressed.
 * No puzzle is in two packs or in both a pack and the starter set.
 *
 * @property id Lower-case letters, digits and `-`, e.g. `more-1`; safe as a file name. The same
 *   id always means the same pack; a changed file under the same id is an update.
 * @property puzzleCount Puzzles in the pack.
 * @property minRating Lowest puzzle rating in the pack.
 * @property maxRating Highest puzzle rating in the pack.
 * @property schemaVersion The puzzle database schema version (`PRAGMA user_version`).
 * @property file Where the `.sqlite.gz` file is: relative to the index's own URL (usually just
 *   its name, next to `packs.json`), or an absolute `http`/`https` URL. Use [fileUrl].
 * @property compressedSize Bytes to download.
 * @property uncompressedSize Bytes of the database after gunzipping; the space it takes.
 * @property sha256 SHA-256 of the **uncompressed** database, 64 lower-case hex digits. Check it
 *   after gunzipping, before using the file.
 */
data class PackEntry(
    val id: String,
    val name: String,
    val description: String,
    val puzzleCount: Int,
    val minRating: Int,
    val maxRating: Int,
    val schemaVersion: Int,
    val file: String,
    val compressedSize: Long,
    val uncompressedSize: Long,
    val sha256: String,
) {
    /** The absolute URL of this pack's file, for an index downloaded from [indexUrl]; null if [indexUrl] is not an absolute URL. */
    fun fileUrl(indexUrl: String): String? = resolvePackUrl(indexUrl, file)
}

/** The list of packs on offer, in the order the index gives them. */
data class PackIndex(val packs: List<PackEntry>)

/**
 * The pack index file, `packs.json`: the first file the app downloads, from wherever the owner
 * hosts the packs (nothing here assumes a host). Built by `build_pack.py`. Version 1:
 *
 * ```
 * {
 *   "format": "chess-puzzles-packs",
 *   "formatVersion": 1,
 *   "packs": [
 *     {
 *       "id": "more-1",
 *       "name": "More puzzles 1",
 *       "description": "200,000 more puzzles ...",
 *       "puzzleCount": 200000,
 *       "minRating": 399,
 *       "maxRating": 3171,
 *       "schemaVersion": 1,
 *       "file": "more-1.sqlite.gz",
 *       "compressedSize": 31000000,
 *       "uncompressedSize": 54000000,
 *       "sha256": "64 lower-case hex digits, of the uncompressed file"
 *     }
 *   ]
 * }
 * ```
 *
 * Unknown fields are ignored, so later versions of `build_pack.py` may add some. Reading fails
 * the same way as the progress export ([DecodeResult]); a pack entry that breaks the rules on
 * [PackEntry] (bad id, duplicate id, bad hash, negative size...) makes the index [DecodeResult.Damaged].
 */
object PackIndexFormat {
    /** The value of the file's `"format"` field. */
    const val FORMAT_NAME = "chess-puzzles-packs"

    /** The newest index version [parse] reads. */
    const val CURRENT_VERSION = 1

    /** The usual file name of the index; the pack files sit beside it. */
    const val FILE_NAME = "packs.json"

    private val json = Json { ignoreUnknownKeys = true }

    private val format = VersionedJsonFormat.first(FORMAT_NAME, "Chess Puzzles pack index") { file ->
        json.decodeFromJsonElement(PackIndexV1.serializer(), file)
    }

    /** Reads the index. Never throws. */
    fun parse(text: String): DecodeResult<PackIndex> = format.decode(text) { it.toModel() }

    private val ID = Regex("[a-z0-9]+(-[a-z0-9]+)*")
    private val SHA256 = Regex("[0-9a-f]{64}")

    private fun PackIndexV1.toModel(): PackIndex {
        val seen = HashSet<String>()
        return PackIndex(packs.mapIndexed { i, p ->
            val where = "packs[$i]"
            require(p.id.length <= 64 && ID.matches(p.id)) {
                "$where.id \"${p.id}\" must be lower-case letters, digits and single dashes"
            }
            require(seen.add(p.id)) { "$where.id \"${p.id}\" is listed twice" }
            require(p.name.isNotBlank()) { "$where.name is empty" }
            require(p.puzzleCount > 0) { "$where.puzzleCount is ${p.puzzleCount}" }
            require(p.minRating <= p.maxRating) { "$where has minRating ${p.minRating} above maxRating ${p.maxRating}" }
            require(p.schemaVersion >= 1) { "$where.schemaVersion is ${p.schemaVersion}" }
            require(p.compressedSize > 0 && p.uncompressedSize > 0) { "$where has a size that is not positive" }
            val sha = p.sha256.lowercase()
            require(SHA256.matches(sha)) { "$where.sha256 is not 64 hex digits" }
            require(isPackLocation(p.file)) {
                "$where.file \"${p.file}\" is neither a relative path nor an http(s) URL"
            }
            PackEntry(
                id = p.id, name = p.name, description = p.description, puzzleCount = p.puzzleCount,
                minRating = p.minRating, maxRating = p.maxRating, schemaVersion = p.schemaVersion,
                file = p.file, compressedSize = p.compressedSize, uncompressedSize = p.uncompressedSize,
                sha256 = sha,
            )
        })
    }

    private fun isPackLocation(file: String): Boolean {
        val uri = try {
            URI(file)
        } catch (e: URISyntaxException) {
            return false
        }
        if (file.isBlank() || uri.isOpaque) return false
        return when (uri.scheme?.lowercase()) {
            null -> uri.rawAuthority == null // "//host/x" would leave the index's host
            "http", "https" -> uri.host != null
            else -> false
        }
    }
}

/**
 * [file] (relative, or absolute) resolved against the URL the index was downloaded from, as a
 * browser would: `https://example.org/packs/packs.json` + `more-1.sqlite.gz` =
 * `https://example.org/packs/more-1.sqlite.gz`. Null if [indexUrl] is not an absolute
 * hierarchical URL or [file] is not a valid URL reference.
 */
fun resolvePackUrl(indexUrl: String, file: String): String? = try {
    var base = URI(indexUrl)
    if (!base.isAbsolute || base.isOpaque) {
        null
    } else {
        // java.net.URI resolves "a" against "https://host" to "https://hosta"; give it a path.
        if (base.rawPath.isNullOrEmpty()) base = URI(base.scheme + "://" + base.rawAuthority + "/")
        base.resolve(URI(file)).toString()
    }
} catch (e: URISyntaxException) {
    null
} catch (e: IllegalArgumentException) {
    null
}

// Version 1 of packs.json, exactly as in the file. FROZEN like ExportV1: a change is a new version.

@Serializable
@SerialName("index")
internal data class PackIndexV1(
    val format: String,
    val formatVersion: Int,
    val packs: List<PackEntryV1>,
)

@Serializable
@SerialName("pack")
internal data class PackEntryV1(
    val id: String,
    val name: String,
    val description: String = "",
    val puzzleCount: Int,
    val minRating: Int,
    val maxRating: Int,
    val schemaVersion: Int,
    val file: String,
    val compressedSize: Long,
    val uncompressedSize: Long,
    val sha256: String,
)

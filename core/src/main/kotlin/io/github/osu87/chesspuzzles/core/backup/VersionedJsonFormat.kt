package io.github.osu87.chesspuzzles.core.backup

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/**
 * Reads a JSON file that names its kind in a `"format"` field and its version in a
 * `"formatVersion"` field, and turns any older version into the newest one.
 *
 * Each version has its own reader, and each new version adds one upgrade step from the version
 * before it. The older readers and steps are never edited, so a file written years ago is read
 * by exactly the code that was written for it, then upgraded step by step:
 *
 * ```
 * val format = VersionedJsonFormat.first("chess-puzzles-export", "Chess Puzzles export", ::readV1)
 *     .then(::readV2, upgrade = ::v1ToV2)   // version 2: v1 files are read by readV1, then upgraded
 * ```
 *
 * A reader or upgrade step reports a damaged file by throwing (as kotlinx.serialization does);
 * [decode] turns that into [DecodeResult.Damaged].
 *
 * @param T What the newest version is read into.
 * @property formatName The value of the `"format"` field, e.g. `chess-puzzles-export`.
 * @property description What the file is called in messages, e.g. `Chess Puzzles export`.
 * @property latestVersion The newest version this app reads (and writes).
 */
internal class VersionedJsonFormat<T> private constructor(
    val formatName: String,
    val description: String,
    val latestVersion: Int,
    private val readers: Map<Int, (JsonObject) -> T>,
) {

    /** This format with one more version: files of [latestVersion] + 1 are read by [read]; older files as before, then [upgrade]d. */
    fun <N> then(read: (JsonObject) -> N, upgrade: (T) -> N): VersionedJsonFormat<N> {
        val next = latestVersion + 1
        val upgraded = readers.mapValues { (_, readOld) -> { file: JsonObject -> upgrade(readOld(file)) } }
        return VersionedJsonFormat(formatName, description, next, upgraded + (next to read))
    }

    /**
     * Reads [text] and turns the newest-version value into what the caller wants with [finish],
     * which may also throw to report a damaged file. Never throws.
     */
    fun <R> decode(text: String, finish: (T) -> R): DecodeResult<R> {
        val body = text.removePrefix("﻿")
        val root = try {
            Json.parseToJsonElement(body)
        } catch (e: Exception) {
            // A file that was cut short or garbled is still recognisable by its format name.
            return if (body.contains("\"$FORMAT_KEY\"") && body.contains("\"$formatName\"")) {
                DecodeResult.Damaged("it is not valid JSON (${shortMessage(e)})")
            } else {
                DecodeResult.WrongFormat(description)
            }
        }
        val file = root as? JsonObject ?: return DecodeResult.WrongFormat(description)
        val name = file[FORMAT_KEY] as? JsonPrimitive
        if (name == null || !name.isString || name.content != formatName) {
            return DecodeResult.WrongFormat(description)
        }

        val versionField = file[VERSION_KEY] as? JsonPrimitive
        val version = versionField?.takeUnless { it.isString }?.intOrNull
            ?: return DecodeResult.Damaged("\"$VERSION_KEY\" is missing or is not a whole number")
        if (version > latestVersion) return DecodeResult.NewerVersion(version, latestVersion)
        val read = readers[version]
            ?: return DecodeResult.Damaged("\"$VERSION_KEY\" is $version, which no version of the app has written")

        return try {
            DecodeResult.Success(finish(read(file)), version)
        } catch (e: Exception) {
            DecodeResult.Damaged(shortMessage(e))
        }
    }

    companion object {
        const val FORMAT_KEY = "format"
        const val VERSION_KEY = "formatVersion"

        /** A format whose first version, 1, is read by [read]. */
        fun <T> first(formatName: String, description: String, read: (JsonObject) -> T): VersionedJsonFormat<T> =
            VersionedJsonFormat(formatName, description, 1, mapOf(1 to read))

        /** The first line of an exception's message, cut to a readable length. */
        internal fun shortMessage(e: Exception): String {
            val line = e.message?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()
                ?: e.javaClass.simpleName
            return if (line.length <= 300) line else line.take(297) + "..."
        }
    }
}

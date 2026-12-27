/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.skin

import java.util.Base64
import java.util.Locale
import org.json.JSONObject

private const val MAX_COLOR = 0xFFFFFF
private const val MAX_PHOTO_CHARS = 682668
private const val MAX_PHOTO_BYTES = 512000
private val SOUND_PACK = Regex("[a-z0-9][a-z0-9-]{0,63}")

private class FileHead(val offset: Int, val bytes: ByteArray) {
    fun matches(content: ByteArray): Boolean = content.size >= offset + bytes.size &&
        bytes.indices.all { content[offset + it] == bytes[it] }
}

private val PHOTO_HEADS = listOf(
    listOf(FileHead(0, byteArrayOf(-1, -40, -1))),
    listOf(FileHead(0, byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10))),
    listOf(FileHead(0, "GIF87a".toByteArray())),
    listOf(FileHead(0, "GIF89a".toByteArray())),
    listOf(FileHead(0, "RIFF".toByteArray()), FileHead(8, "WEBP".toByteArray()))
)

fun isPhotoFile(content: ByteArray): Boolean =
    content.size <= MAX_PHOTO_BYTES && PHOTO_HEADS.any { heads -> heads.all { it.matches(content) } }

internal class SkinReading(private val json: JSONObject) {
    var repaired = false
        private set

    fun design(): SkinDesign {
        val plain = SkinDesign()
        val background = color("background") ?: plain.background
        return SkinDesign(
            background = background,
            keyBackground = color("keyBackground") ?: plain.keyBackground,
            keyForeground = color("keyForeground") ?: plain.keyForeground,
            accent = color("accent") ?: plain.accent,
            actionBackground = color("actionBackground") ?: plain.actionBackground,
            cornerRadius = number("cornerRadius", plain.cornerRadius, 0.0, 20.0),
            borderWidth = number("borderWidth", plain.borderWidth, 0.0, 2.0),
            shadow = number("shadow", plain.shadow, 0.0, 0.4),
            pattern = pattern(),
            monospaced = flag("monospaced"),
            keyShape = named("keyShape", plain.keyShape),
            keyMaterial = named("keyMaterial", plain.keyMaterial),
            keyOpacity = number("keyOpacity", plain.keyOpacity, 0.25, 1.0),
            gradientEnd = if (value("gradientEnd") == null) null else color("gradientEnd") ?: background,
            gradientHorizontal = flag("gradientHorizontal"),
            patternOpacity = number("patternOpacity", plain.patternOpacity, 0.0, 0.5),
            customBorderColor = color("customBorderColor"),
            photo = photo(),
            photoShade = number("photoShade", plain.photoShade, 0.0, 0.8),
            photoPosition = number("photoPosition", plain.photoPosition, 0.0, 1.0),
            soundPack = soundPack(),
            pressAnimation = animation()
        )
    }

    private fun value(key: String): Any? = json.opt(key).takeUnless { it == JSONObject.NULL }

    private fun <T : Any> accepted(key: String, read: (Any) -> T?): T? {
        val given = value(key) ?: return null
        return read(given).also { if (it == null) repaired = true }
    }

    private fun whole(given: Any): Long? = if (given is Int || given is Long) (given as Number).toLong() else null

    private fun color(key: String): Int? = accepted(key) { given ->
        whole(given)?.takeIf { it in 0..MAX_COLOR }?.toInt()
    }

    private fun number(key: String, default: Double, min: Double, max: Double): Double {
        val given = accepted(key) { (it as? Number)?.toDouble()?.takeIf(Double::isFinite) } ?: return default
        val kept = given.coerceIn(min, max)
        if (kept != given) repaired = true
        return kept
    }

    private fun pattern(): SkinPattern {
        val given = accepted("pattern", ::whole) ?: return SkinPattern.NONE
        val kept = given.coerceIn(0, SkinPattern.values().lastIndex.toLong())
        if (kept != given) repaired = true
        return SkinPattern.values()[kept.toInt()]
    }

    private fun flag(key: String): Boolean = accepted(key) { it as? Boolean } ?: false

    private inline fun <reified T : Enum<T>> named(key: String, default: T): T = accepted(key) { given ->
        enumValues<T>().firstOrNull { it.name.lowercase(Locale.ROOT) == given }
    } ?: default

    private fun photo(): SkinPhoto? = accepted("photo") { given ->
        val text = (given as? String)?.takeIf { it.length <= MAX_PHOTO_CHARS && it.length % 4 == 0 }
        val bytes = text?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
        bytes?.takeIf(::isPhotoFile)?.let(::SkinPhoto)
    }

    private fun soundPack(): String =
        (value("soundPack") as? String)?.takeIf(SOUND_PACK::matches) ?: SkinDesign.DEFAULT_SOUND_PACK

    private fun animation(): PressAnimation = PressAnimation.values()
        .firstOrNull { it.name.lowercase(Locale.ROOT) == value("pressAnimation") } ?: PressAnimation.NONE
}

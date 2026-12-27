/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.skin

import java.util.Base64
import java.util.Locale
import org.json.JSONObject

enum class KeyShape { ROUNDED, CAPSULE, TICKET, PEBBLE }

enum class KeyMaterial { FLAT, RAISED, GLASS, PAPER }

enum class SkinPattern { NONE, DOTS, GRID, WAVES }

enum class PressAnimation { NONE, BOUNCE, RIPPLE, GLOW, LIFT }

fun Int.opaque(): Int = this or (0xFF shl 24)

class SkinPhoto(val bytes: ByteArray) {
    override fun equals(other: Any?): Boolean = other is SkinPhoto && bytes.contentEquals(other.bytes)

    override fun hashCode(): Int = bytes.contentHashCode()

    internal fun encoded(): String = Base64.getEncoder().encodeToString(bytes)
}

data class SkinDesign(
    val background: Int = 0xE8F0EB,
    val keyBackground: Int = 0xFFFFFF,
    val keyForeground: Int = 0x17251D,
    val accent: Int = 0x185C47,
    val actionBackground: Int = 0x185C47,
    val cornerRadius: Double = 8.0,
    val borderWidth: Double = 0.0,
    val shadow: Double = 0.0,
    val pattern: SkinPattern = SkinPattern.NONE,
    val monospaced: Boolean = false,
    val keyShape: KeyShape = KeyShape.ROUNDED,
    val keyMaterial: KeyMaterial = KeyMaterial.FLAT,
    val keyOpacity: Double = 1.0,
    val gradientEnd: Int? = null,
    val gradientHorizontal: Boolean = false,
    val patternOpacity: Double = 0.15,
    val customBorderColor: Int? = null,
    val photo: SkinPhoto? = null,
    val photoShade: Double = 0.25,
    val photoPosition: Double = 0.5,
    val soundPack: String = DEFAULT_SOUND_PACK,
    val pressAnimation: PressAnimation = PressAnimation.NONE
) {
    fun toJson(photo: Boolean): JSONObject {
        val json = JSONObject()
            .put("background", background)
            .put("keyBackground", keyBackground)
            .put("keyForeground", keyForeground)
            .put("accent", accent)
            .put("actionBackground", actionBackground)
            .put("cornerRadius", cornerRadius)
            .put("borderWidth", borderWidth)
            .put("shadow", shadow)
            .put("pattern", pattern.ordinal)
            .put("monospaced", monospaced)
            .put("keyShape", keyShape.stored())
            .put("keyMaterial", keyMaterial.stored())
            .put("keyOpacity", keyOpacity)
            .put("gradientHorizontal", gradientHorizontal)
            .put("patternOpacity", patternOpacity)
            .put("photoShade", photoShade)
            .put("photoPosition", photoPosition)
            .put("soundPack", soundPack)
            .put("pressAnimation", pressAnimation.stored())
        gradientEnd?.let { json.put("gradientEnd", it) }
        customBorderColor?.let { json.put("customBorderColor", it) }
        if (photo) this.photo?.let { json.put("photo", it.encoded()) }
        return json
    }

    companion object {
        const val DEFAULT_SOUND_PACK = "default"

        fun fromStored(json: JSONObject): SkinDesign = SkinReading(json).design()

        fun fromCommunity(json: JSONObject): SkinDesign? {
            val reading = SkinReading(json)
            val design = reading.design()
            if (reading.repaired) return null
            return design.copy(soundPack = DEFAULT_SOUND_PACK, pressAnimation = PressAnimation.NONE)
        }
    }
}

private fun Enum<*>.stored(): String = name.lowercase(Locale.ROOT)

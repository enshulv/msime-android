/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.upgrade

import app.msime.android.skin.Look
import app.msime.android.skin.PressAnimation
import app.msime.android.skin.SkinDesign
import app.msime.android.skin.SkinLibrary
import java.io.File
import org.json.JSONObject

private const val MAX_OLD_LIBRARY_BYTES = 9_000_000L
private const val CURRENT_SKIN_ID = "legacy-current"
private const val THEME = "theme:"
private const val DESIGN = "design:"
private const val SYSTEM = "system"
private const val CUSTOM = "custom"
private val DARK_THEMES = setOf("shuishan", "night", "ink")
private val LIGHT_THEMES = setOf("light", "paper")
private val OLD_THEMES = DARK_THEMES + LIGHT_THEMES + SYSTEM + CUSTOM
internal const val BROKEN_LIBRARY = "broken_file:CustomSkins/library.json"
private const val NOT_BROUGHT = "skins_skipped:"

class SkinNames(val current: String, val copySuffix: String)

internal class BroughtLibrary(val renamed: Map<String, String>, val notes: List<String>)

internal class BroughtChoices(val looks: Map<Boolean, Look>, val notes: List<String>)

internal fun bringLibrary(file: File, library: SkinLibrary, names: SkinNames): BroughtLibrary {
    if (!file.isFile) return BroughtLibrary(emptyMap(), emptyList())
    val text = file.takeIf { it.length() <= MAX_OLD_LIBRARY_BYTES }?.readText()
    val outcome = text?.let { library.importAll(it, names.copySuffix) }
        ?: return BroughtLibrary(emptyMap(), listOf(BROKEN_LIBRARY))
    val notes = listOfNotNull("$NOT_BROUGHT${outcome.failed}".takeIf { outcome.failed > 0 })
    return BroughtLibrary(outcome.ids.filter { (old, new) -> old != new }, notes)
}

internal fun bringChoices(
    preferences: JSONObject,
    library: SkinLibrary,
    names: SkinNames,
    renamed: Map<String, String>
): BroughtChoices {
    val custom = preferences.group("custom_theme")
    val applied = custom.group("keyboard").takeIf { it.length() > 0 }?.let(SkinDesign::fromStored)
    val current = applied?.let { design ->
        library.list().firstOrNull { paintsTheSame(library.design(it.id), design) }?.id
            ?: library.keep(names.current, design, CURRENT_SKIN_ID, names.copySuffix)
    }
    val notes = listOfNotNull("${NOT_BROUGHT}1".takeIf { applied != null && current == null })

    fun saved(id: String): Look? = library.design(id)?.let { Look.Design(id, it) }

    fun choice(dark: Boolean): Look? {
        val key = if (dark) "android_keyboard_skin_dark" else "android_keyboard_skin_light"
        val slot = preferences.text(key, "")
        if (slot.startsWith(DESIGN)) {
            val id = slot.removePrefix(DESIGN)
            saved(renamed[id] ?: id)?.let { return it }
        }
        val theme = slot.removePrefix(THEME).takeIf { slot.startsWith(THEME) && it in OLD_THEMES }
            ?: preferences.text("global_theme", SYSTEM)
        return when {
            theme in (if (dark) LIGHT_THEMES else DARK_THEMES) -> null

            theme == CUSTOM -> current?.let(::saved)
                ?: custom.text("base", SYSTEM).takeIf { it in DARK_THEMES || it in LIGHT_THEMES }?.let(Look::Theme)

            theme in DARK_THEMES || theme in LIGHT_THEMES -> Look.Theme(theme)

            else -> null
        }
    }

    val forced = preferences.text("screen_keyboard_theme", "")
    val looks = listOf(false to choice(forced == "dark"), true to choice(forced != "light"))
        .mapNotNull { (dark, look) -> look?.let { dark to it } }
        .toMap()
    return BroughtChoices(looks, notes)
}

private fun paintsTheSame(saved: SkinDesign?, applied: SkinDesign): Boolean {
    fun painted(design: SkinDesign) =
        design.copy(soundPack = SkinDesign.DEFAULT_SOUND_PACK, pressAnimation = PressAnimation.NONE)
    return saved != null && painted(saved) == painted(applied)
}

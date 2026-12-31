/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.skin

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.choose

sealed interface Look {
    data class Theme(val id: String) : Look

    data class Design(val id: String, val design: SkinDesign) : Look
}

private const val THEME = "theme:"
private const val DESIGN = "design:"

internal class SkinPreviewContext(base: Context, val selected: Look.Design?) : ContextWrapper(base) {
    override fun getApplicationContext(): Context = this
}

class SkinChoice(private val settings: SharedPreferences, private val design: (String) -> SkinDesign?) {
    fun chosen(dark: Boolean): Look = picked(dark) ?: Look.Theme(settings.choose(SettingKeys.AndroidKeyboardTheme))

    fun picked(dark: Boolean): Look? {
        val slot = stored(dark)
        if (!slot.startsWith(DESIGN)) return themePicked(dark)
        val id = slot.removePrefix(DESIGN)
        return design(id)?.let { Look.Design(id, it) }
    }

    fun themePicked(dark: Boolean): Look.Theme? {
        val slot = stored(dark)
        val theme = slot.removePrefix(THEME)
        if (slot.startsWith(THEME) && theme in SettingKeys.AndroidKeyboardTheme.VALUES) return Look.Theme(theme)
        return null
    }

    fun choose(dark: Boolean, look: Look?) {
        val editor = settings.edit()
        when (look) {
            null -> editor.remove(key(dark))
            else -> editor.putString(key(dark), encoded(look))
        }
        editor.apply()
    }

    fun adopt(looks: Map<Boolean, Look>): Boolean {
        if (settings.contains(SettingKeys.AndroidKeyboardTheme.STORAGE)) return true
        val editor = settings.edit()
        for ((dark, look) in looks) {
            if (!settings.contains(key(dark))) editor.putString(key(dark), encoded(look))
        }
        return editor.commit()
    }

    fun settler(): (((String) -> String?)?, Boolean) -> Unit {
        val before = listOf(false, true).associateWith(::stored)
        return { arrived, unchangedStays ->
            val editor = settings.edit()
            for ((dark, local) in before) {
                val incoming = stored(dark)
                val value = if (unchangedStays && incoming == local) local else settled(local, incoming, arrived)
                if (value.isEmpty()) editor.remove(key(dark)) else editor.putString(key(dark), value)
            }
            editor.apply()
        }
    }

    private fun settled(local: String, incoming: String, arrived: ((String) -> String?)?): String {
        if (arrived == null) return local
        if (!incoming.startsWith(DESIGN)) return incoming
        val here = arrived(incoming.removePrefix(DESIGN)) ?: return local
        return DESIGN + here
    }

    fun forget(id: String) {
        for (dark in listOf(false, true)) {
            if (stored(dark) == DESIGN + id) choose(dark, null)
        }
    }

    private fun encoded(look: Look): String = when (look) {
        is Look.Theme -> THEME + look.id
        is Look.Design -> DESIGN + look.id
    }

    private fun stored(dark: Boolean): String = settings.getString(key(dark), "").orEmpty()

    private fun key(dark: Boolean): String = if (dark) {
        SettingKeys.AndroidKeyboardSkinDark.STORAGE
    } else {
        SettingKeys.AndroidKeyboardSkinLight.STORAGE
    }

    companion object {
        fun of(context: Context): SkinChoice {
            val app = context.applicationContext
            return SkinChoice(SettingsStore(context).raw()) { id ->
                if (app is SkinPreviewContext) {
                    app.selected?.takeIf { it.id == id }?.design
                } else {
                    SkinLibrary.of(context).current(id)
                }
            }
        }
    }
}

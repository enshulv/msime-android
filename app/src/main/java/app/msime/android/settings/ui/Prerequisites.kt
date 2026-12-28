/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings.ui

import android.content.Context
import app.msime.android.R
import app.msime.android.services.voice.polishesWithDeepSeek
import app.msime.android.settings.Effect
import app.msime.android.settings.LocalizedCatalog
import app.msime.android.settings.Need
import app.msime.android.settings.SettingAsset
import app.msime.android.settings.SettingEntry
import app.msime.android.settings.SettingFacts
import app.msime.android.settings.SettingNeeds
import app.msime.android.settings.SettingPage
import app.msime.android.settings.SettingsStore
import app.msime.android.skin.Look
import app.msime.android.skin.SkinChoice
import java.util.ServiceLoader

data class Prerequisite(val blocked: Boolean, val hidden: Boolean, val message: String, val options: Map<Any, String>) {
    val stopped: Boolean get() = blocked || hidden
}

class Prerequisites(private val context: Context, private val facts: SettingFacts = factsOf(context)) {
    private val entries by lazy { LocalizedCatalog.entries(context).associateBy { it.key } }

    fun of(entry: SettingEntry): Prerequisite {
        val unmet = SettingNeeds.of(entry.key).filterNot { it.met(facts) }
        val stop = unmet.firstOrNull { it.options.isEmpty() && it.effect != Effect.NOTE }
        val said = stop?.let(::listOf) ?: unmet
        return Prerequisite(
            blocked = stop?.effect == Effect.BLOCK,
            hidden = stop?.effect == Effect.HIDE,
            message = said.map { text(it, entry.page) }.distinct().joinToString("\n"),
            options = unmet.flatMap { need -> need.options.map { it to text(need, entry.page) } }.toMap()
        )
    }

    fun of(key: String): Prerequisite? = entries[key]?.let(::of)

    private fun text(need: Need, shownOn: SettingPage?): String {
        val about = need.about.mapNotNull(entries::get).map { other ->
            val page = other.page
            if (page == null || page == shownOn) {
                context.getString(R.string.need_ref_here, other.title)
            } else {
                val name = context.resources.getStringArray(R.array.setting_pages)[page.ordinal]
                context.getString(R.string.need_ref_there, other.title, name)
            }
        }
        return context.getString(need.reason, *about.toTypedArray())
    }

    companion object {
        fun factsOf(context: Context): SettingFacts = SettingFacts(
            SettingsStore(context),
            { listOf(false, true).map { dark -> SkinChoice.of(context).chosen(dark) is Look.Design } },
            ::polishesWithDeepSeek,
            { name -> installed(context, name) }
        )

        private fun installed(context: Context, name: String): Boolean =
            ServiceLoader.load(SettingAsset::class.java, SettingAsset::class.java.classLoader)
                .firstOrNull { it.name == name }?.installed(context) ?: true
    }
}

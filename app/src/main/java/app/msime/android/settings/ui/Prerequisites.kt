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
import app.msime.android.settings.SettingControl
import app.msime.android.settings.SettingEntry
import app.msime.android.settings.SettingFacts
import app.msime.android.settings.SettingLevel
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

    fun of(entry: SettingEntry): Prerequisite = of(entry.key, entry.page, entry.level)

    fun of(item: SearchItem): Prerequisite = entries[item.anchor]?.let(::of) ?: of(item.anchor, item.page, item.level)

    fun of(key: String): Prerequisite? = entries[key]?.let(::of)

    private fun of(key: String, page: SettingPage?, level: SettingLevel): Prerequisite {
        val unmet = SettingNeeds.of(key).filterNot { it.met(facts) }
        val stop = unmet.firstOrNull { it.options.isEmpty() && it.effect != Effect.NOTE }
        val said = stop?.let(::listOf) ?: unmet
        return Prerequisite(
            blocked = stop?.effect == Effect.BLOCK,
            hidden = stop?.effect == Effect.HIDE,
            message = said.map { text(it, page, level) }.distinct().joinToString("\n"),
            options = unmet.flatMap { need -> need.options.map { it to text(need, page, level) } }.toMap()
        )
    }

    private fun text(need: Need, shownOn: SettingPage?, shownAt: SettingLevel): String {
        val about = need.about.mapNotNull(entries::get)
        val places = about.map { placeOf(it, shownOn, shownAt) }
        val choice = about.firstOrNull()?.takeIf { need.choice.isNotEmpty() }?.let { labelOf(it, need.choice) }
        return context.getString(need.reason, *(places + listOfNotNull(choice)).toTypedArray())
    }

    private fun placeOf(other: SettingEntry, shownOn: SettingPage?, shownAt: SettingLevel): String {
        val page = other.page
        val tucked = other.level != SettingLevel.BASIC
        if (page == null || page == shownOn) {
            val besideIt = !tucked || shownAt != SettingLevel.BASIC
            val format = if (besideIt) R.string.need_ref_here else R.string.need_ref_here_advanced
            return context.getString(format, other.title)
        }
        val name = context.resources.getStringArray(R.array.setting_pages)[page.ordinal]
        val format = if (tucked) R.string.need_ref_there_advanced else R.string.need_ref_there
        return context.getString(format, other.title, name)
    }

    private fun labelOf(entry: SettingEntry, value: String): String {
        val control = entry.control as SettingControl.Choice
        return control.labels[control.values.indexOf(value)]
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

/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings.ui

import android.content.Context
import app.msime.android.R
import app.msime.android.credentials.CredentialEditor
import app.msime.android.credentials.CredentialStatus
import app.msime.android.services.voice.polishesWithDeepSeek
import app.msime.android.settings.Effect
import app.msime.android.settings.LocalizedCatalog
import app.msime.android.settings.Need
import app.msime.android.settings.SettingAsset
import app.msime.android.settings.SettingEntry
import app.msime.android.settings.SettingFacts
import app.msime.android.settings.SettingNeeds
import app.msime.android.settings.SettingsStore
import app.msime.android.skin.Look
import app.msime.android.skin.SkinChoice
import java.util.ServiceLoader

data class Prerequisite(
    val blocked: Boolean,
    val hidden: Boolean,
    val message: String,
    val options: Map<Any, String>,
    val keepsOne: Boolean = false,
    private val waitsFor: List<List<String>> = emptyList()
) {
    val stopped: Boolean get() = blocked || hidden

    fun decidedBy(neighbours: Set<String>): Boolean = waitsFor.any { it.isNotEmpty() && neighbours.containsAll(it) }
}

class Prerequisites(private val context: Context, private val facts: SettingFacts = factsOf(context)) {
    private val entries by lazy { LocalizedCatalog.entries(context).associateBy { it.key } }

    fun of(entry: SettingEntry): Prerequisite {
        val unmet = SettingNeeds.of(entry.key).filterNot { it.met(facts) }
        val stops = unmet.filter { it.options.isEmpty() && it.effect != Effect.NOTE }
        val stop = stops.firstOrNull()
        val said = stop?.let(::listOf) ?: unmet
        return Prerequisite(
            blocked = stop?.effect == Effect.BLOCK,
            hidden = stop?.effect == Effect.HIDE,
            message = said.map { text(it, entry) }.distinct().joinToString("\n"),
            options = unmet.flatMap { need -> need.options.map { it to text(need, entry) } }.toMap(),
            keepsOne = stops.isNotEmpty() && stops.all { it.keepsOne },
            waitsFor = stops.filterNot { it.keepsOne }.map { it.about }
        )
    }

    fun of(key: String): Prerequisite? = entries[key]?.let(::of)

    private fun text(need: Need, shown: SettingEntry): String {
        val here = DesignPages.pageOfKey(shown.key)
        val about = need.about.mapNotNull(entries::get).map { other ->
            val page = DesignPages.pageOfKey(other.key)
            if (page == null || page == here) {
                context.getString(R.string.need_ref_here, other.title)
            } else {
                context.getString(R.string.need_ref_there, other.title, context.getString(page.titleRes))
            }
        }
        return context.getString(need.reason, *about.toTypedArray())
    }

    companion object {
        fun factsOf(context: Context): SettingFacts = SettingFacts(
            SettingsStore(context),
            { listOf(false, true).map { dark -> SkinChoice.of(context).chosen(dark) is Look.Design } },
            ::polishesWithDeepSeek,
            { name -> installed(context, name) },
            { key -> CredentialEditor.open(context).status(key) != CredentialStatus.Empty }
        )

        private fun installed(context: Context, name: String): Boolean =
            ServiceLoader.load(SettingAsset::class.java, SettingAsset::class.java.classLoader)
                .firstOrNull { it.name == name }?.installed(context) ?: true
    }
}

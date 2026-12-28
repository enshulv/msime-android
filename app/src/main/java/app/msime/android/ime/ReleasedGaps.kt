/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import app.msime.android.R
import app.msime.android.credentials.CredentialEditor
import app.msime.android.engine.typesPinyinLetters
import app.msime.android.settings.LocalizedCatalog
import app.msime.android.settings.ReleasedGaps
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.read
import app.msime.android.upgrade.Category
import app.msime.android.upgrade.LegacyUpgrade
import app.msime.android.upgrade.NoteKind
import app.msime.android.upgrade.SecretSaver
import app.msime.android.upgrade.UpgradeRunner
import app.msime.android.upgrade.releasedUpgrade

internal fun releasedUpgradeHere(context: Context): LegacyUpgrade {
    val secrets = SecretSaver { id, oldAddress, secret ->
        saveReleasedSecret(CredentialEditor.open(context), SettingsStore(context), id, oldAddress, secret)
    }
    return releasedUpgrade(context, secrets, releasedSendingRules(context))
}

internal fun releasedGapsOf(context: Context): ReleasedGaps {
    val upgrade = releasedUpgradeHere(context)
    if (!upgrade.hasReleasedData()) return ReleasedGaps.Known(emptyList())
    if (!upgrade.settled()) {
        return if (UpgradeRunner.running) ReleasedGaps.Pending else ReleasedGaps.Known(emptyList())
    }
    val entries = LocalizedCatalog.entries(context)
    val listed = upgrade.unsupported().filter(NoteKind.Companion::isShown).sorted()
    val (switches, others) = listed.partition { NoteKind.of(it) == NoteKind.KEPT_OFF }
    val switched = switches.map { item ->
        val storage = item.substringAfter(':').substringBefore('@')
        entries.first { it.storage == storage }.title
    }
    val failed = upgrade.failures().keys.sorted().map { context.getString(categoryName(it)) }
    val missing = others.map { item -> context.getString(NoteKind.of(item)?.group ?: R.string.released_gap_other) }
    val notes = phraseNotes(context, upgrade) + translationNotes(context, upgrade)
    return ReleasedGaps.Known((switched + failed + missing).distinct(), notes)
}

private fun typesPinyin(context: Context): Boolean =
    SettingsStore(context).chosenScheme()?.engine?.typesPinyinLetters != false

private fun capitalsStayLiteral(context: Context): Boolean =
    typesPinyin(context) && SettingsStore(context).read(SettingKeys.AndroidUppercaseLiteral)

internal fun offersPhraseSwitch(context: Context, upgrade: LegacyUpgrade): Boolean {
    val brought = upgrade.broughtPhrases() ?: return false
    return brought.coded > 0 && brought.mixedIn && typesPinyin(context)
}

internal fun phraseNotes(context: Context, upgrade: LegacyUpgrade): List<String> {
    val brought = upgrade.broughtPhrases() ?: return emptyList()
    val reach = when {
        !typesPinyin(context) -> R.string.released_data_phrases_other_scheme
        offersPhraseSwitch(context, upgrade) -> R.string.released_data_phrases_in_candidates
        else -> null
    }
    return listOfNotNull(
        context.getString(R.string.released_data_phrases_brought, brought.coded + brought.common),
        context.getString(R.string.released_data_phrases_common_code).takeIf { brought.common > 0 },
        reach?.let(context::getString),
        context.getString(R.string.released_data_phrases_capital).takeIf { capitalsStayLiteral(context) }
    )
}

internal fun categoryName(category: Category): Int = when (category) {
    Category.SETTINGS -> R.string.released_data_settings
    Category.SECRETS -> R.string.released_data_secrets
    Category.WORDS -> R.string.released_data_words
    Category.PHRASES -> R.string.released_data_phrases
    Category.COMMON_PHRASES -> R.string.released_data_common
    Category.PENDING -> R.string.released_data_pending
    Category.HELPCODES -> R.string.released_data_helpcodes
    Category.CLIPBOARD -> R.string.released_data_clipboard
    Category.TRANSLATIONS -> R.string.released_data_translations
    Category.RECENTS -> R.string.released_data_recents
    Category.APP_MODES -> R.string.released_data_modes
    Category.STATISTICS -> R.string.released_data_statistics
    Category.SKINS -> R.string.released_data_skins
    Category.SKIN_CHOICES -> R.string.released_data_skin_choices
    Category.PACKS -> R.string.released_data_packs
    Category.DICTIONARIES -> R.string.released_data_dictionaries
}

internal fun translationNotes(context: Context, upgrade: LegacyUpgrade): List<String> {
    val entries = upgrade.broughtTranslations()
    if (entries == 0) return emptyList()
    return listOf(context.getString(R.string.released_data_translation_entries, entries))
}

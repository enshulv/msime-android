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
import app.msime.android.skin.SkinLibrary
import app.msime.android.upgrade.Category
import app.msime.android.upgrade.LegacyUpgrade
import app.msime.android.upgrade.SecretSaver
import app.msime.android.upgrade.UpgradeRunner
import app.msime.android.upgrade.releasedUpgrade

private const val KEPT_OFF = "kept_off:"

private val GROUPS = mapOf(
    R.string.released_data_settings to listOf("broken_file", "old_settings_unreadable"),
    R.string.released_gap_keys to listOf("secret", "service_key", "custom_translation", "ai_key_unplaced"),
    R.string.released_gap_habits to
        listOf("habits", "ranked_far", "typo", "selection_counts", "words_unranked"),
    R.string.released_data_words to listOf("words_skipped", "skipped", "batch_skipped", "english", "cantonese"),
    R.string.released_data_clipboard to
        listOf("clipboard_withheld", "clipboard_off", "clipboard_skipped", "clipboard_categories", "guest_clipboard"),
    R.string.released_gap_looks to listOf("looks", "skins_skipped", "imported_skins", "backup_skins"),
    R.string.released_gap_wordbooks to listOf("wordbooks", "progress"),
    R.string.released_data_common to listOf("notes", "categories"),
    R.string.released_data_statistics to listOf("statistics", "statistics_auth"),
    R.string.released_data_phrases to
        listOf(
            "shuangpin_copies_owed",
            "phrase_slots",
            "positions_unconverted",
            "broken_phrase_table",
            "packs_off",
            "phrase_tables_merged"
        ),
    R.string.released_gap_account to listOf("account", "guest_mode"),
    R.string.released_gap_services to listOf("asr", "polish", "feature", "translation_ai"),
    R.string.released_gap_schemes to
        listOf(
            "scheme",
            "keyboard",
            "fuzzy",
            "shuangpin",
            "helpcode",
            "nine_key_custom",
            "nine_key_symbols",
            "broken_helpcode_pack"
        )
)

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
    val (switches, others) = upgrade.unsupported().sorted().partition { it.startsWith(KEPT_OFF) }
    val switched = switches.map { item ->
        val storage = item.removePrefix(KEPT_OFF).substringBefore('@')
        entries.first { it.storage == storage }.title
    }
    val failed = upgrade.failures().keys.sorted().map { context.getString(categoryName(it)) }
    val missing = others.map { item ->
        val kind = item.substringBefore(':')
        val group = GROUPS.entries.firstOrNull { kind in it.value }?.key ?: R.string.released_gap_other
        context.getString(group)
    }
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

internal fun skinNotes(context: Context): List<String> {
    if (SkinLibrary.of(context).list().isEmpty()) return emptyList()
    return listOf(context.getString(R.string.released_data_skins_waiting))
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

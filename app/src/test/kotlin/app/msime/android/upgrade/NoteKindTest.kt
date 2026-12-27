package app.msime.android.upgrade

import app.msime.android.R
import app.msime.android.R.string as text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NoteKindTest {
    @Test
    fun storedNamesAreTheOnesAlreadyOnDevices() {
        val names = """
            broken_file broken_file:android-settings.json broken_file:CustomSkins/library.json
            old_settings_unreadable secret service_key custom_translation ai_key_unplaced
            habits ranked_far typo selection_counts words_unranked
            words_skipped skipped batch_skipped english cantonese
            clipboard_withheld clipboard_off clipboard_skipped clipboard_categories guest_clipboard
            looks skins_skipped imported_skins backup_skins wordbooks progress notes categories
            statistics statistics_auth
            shuangpin_copies_owed phrase_slots positions_unconverted broken_phrase_table packs_off
            phrase_tables_merged account guest_mode
            asr polish feature:translation feature:ai translation_ai
            scheme keyboard fuzzy shuangpin helpcode nine_key_custom nine_key_symbols broken_helpcode_pack
            replies plugins mentions clocks voice_models collections broken_collection pending_restore
            snapshot_requests corrupt_backup other_files webdav_unused kept_off backup:partial
            edition:japanese edition:zhuyin edition:vietnamese edition:tibetan
            ai_key_carried layout_needs_editing webdav_remote builtin_words backup_skins_brought
            translation_entries phrases_coded phrases_common packs_kept_out
            disabled_phrases skins_unfinished phrase_positions skins theme
        """.trim().split(Regex("\\s+"))

        assertEquals(names.sorted(), NoteKind.values().map { it.stored }.sorted())
    }

    @Test
    fun aRecordedItemIsReadBackAsTheKindThatWroteIt() {
        for (kind in NoteKind.values()) {
            assertEquals(kind, NoteKind.of(Note(kind).stored))
            if (':' !in kind.stored) assertEquals(kind, NoteKind.of(Note(kind, "3").stored))
        }
        assertEquals(NoteKind.BROKEN_FILE, NoteKind.of("broken_file:keyboard-feedback.json"))
        assertEquals(NoteKind.BROKEN_DEVICE_SETTINGS, NoteKind.of("broken_file:android-settings.json"))
        assertNull(NoteKind.of("edition:pinyin"))
        assertNull(NoteKind.of("never_written:1"))
    }

    @Test
    fun onlyContentNotYetBroughtOverKeepsTheOldData() {
        val blocking = setOf(
            "broken_file:CustomSkins/library.json",
            "looks",
            "skins_skipped",
            "imported_skins",
            "wordbooks",
            "progress",
            "broken_phrase_table",
            "collections",
            "broken_collection",
            "disabled_phrases",
            "skins_unfinished"
        )

        assertEquals(blocking, NoteKind.values().filter { it.blocksRemoval }.map { it.stored }.toSet())
    }

    @Test
    fun eachKindKeepsItsHomeCardGroupAndItsWording() {
        val expected = mapOf(
            R.string.released_data_settings to mapOf(
                NoteKind.BROKEN_FILE to text.released_data_broken_file,
                NoteKind.BROKEN_DEVICE_SETTINGS to text.released_data_broken_device,
                NoteKind.BROKEN_SKIN_LIBRARY to text.released_data_broken_skins,
                NoteKind.OLD_SETTINGS_UNREADABLE to text.released_data_old_settings_unreadable
            ),
            R.string.released_gap_keys to mapOf(
                NoteKind.SECRET to text.released_data_secret,
                NoteKind.SERVICE_KEY to text.released_data_service_key,
                NoteKind.CUSTOM_TRANSLATION to text.released_data_custom_translation,
                NoteKind.AI_KEY_UNPLACED to text.released_data_ai_key_unplaced
            ),
            R.string.released_gap_habits to mapOf(
                NoteKind.HABITS to text.released_data_habits,
                NoteKind.RANKED_FAR to text.released_data_ranked_far,
                NoteKind.TYPO to text.released_data_typo,
                NoteKind.SELECTION_COUNTS to text.released_data_selection_counts,
                NoteKind.WORDS_UNRANKED to text.released_data_words_unranked
            ),
            R.string.released_data_words to mapOf(
                NoteKind.WORDS_SKIPPED to text.released_data_words_skipped,
                NoteKind.SKIPPED to text.released_data_skipped,
                NoteKind.BATCH_SKIPPED to text.released_data_batch_skipped,
                NoteKind.ENGLISH to text.released_data_english,
                NoteKind.CANTONESE to text.released_data_cantonese
            ),
            R.string.released_data_clipboard to mapOf(
                NoteKind.CLIPBOARD_WITHHELD to text.released_data_clipboard_withheld,
                NoteKind.CLIPBOARD_OFF to text.released_data_clipboard_off,
                NoteKind.CLIPBOARD_SKIPPED to text.released_data_clipboard_skipped,
                NoteKind.CLIPBOARD_CATEGORIES to text.released_data_clipboard_categories,
                NoteKind.GUEST_CLIPBOARD to text.released_data_guest_clipboard
            ),
            R.string.released_gap_looks to mapOf(
                NoteKind.LOOKS to text.released_data_looks,
                NoteKind.SKINS_SKIPPED to text.released_data_skins_skipped,
                NoteKind.IMPORTED_SKINS to text.released_data_imported_skins,
                NoteKind.BACKUP_SKINS to text.released_data_backup_skins
            ),
            R.string.released_gap_wordbooks to mapOf(
                NoteKind.WORDBOOKS to text.released_data_wordbooks,
                NoteKind.PROGRESS to text.released_data_progress
            ),
            R.string.released_data_common to mapOf(
                NoteKind.NOTES to text.released_data_notes,
                NoteKind.CATEGORIES to text.released_data_categories
            ),
            R.string.released_data_statistics to mapOf(
                NoteKind.STATISTICS to NoteWording.StatisticsReset,
                NoteKind.STATISTICS_AUTH to text.released_data_statistics_auth
            ),
            R.string.released_data_phrases to mapOf(
                NoteKind.SHUANGPIN_COPIES_OWED to text.released_data_shuangpin_owed,
                NoteKind.PHRASE_SLOTS to text.released_data_phrase_slots,
                NoteKind.POSITIONS_UNCONVERTED to text.released_data_positions_unconverted,
                NoteKind.BROKEN_PHRASE_TABLE to text.released_data_broken_phrase_table,
                NoteKind.PACKS_OFF to text.released_data_packs_off,
                NoteKind.PHRASE_TABLES_MERGED to text.released_data_phrase_tables_merged
            ),
            R.string.released_gap_account to mapOf(
                NoteKind.ACCOUNT to text.released_data_account,
                NoteKind.GUEST_MODE to text.released_data_guest_mode
            ),
            R.string.released_gap_services to mapOf(
                NoteKind.ASR to text.released_data_asr,
                NoteKind.POLISH to text.released_data_polish,
                NoteKind.FEATURE_TRANSLATION to text.released_data_translation,
                NoteKind.FEATURE_AI to text.released_data_ai,
                NoteKind.TRANSLATION_AI to text.released_data_translation_ai
            ),
            R.string.released_gap_schemes to mapOf(
                NoteKind.SCHEME to text.released_data_scheme,
                NoteKind.KEYBOARD to text.released_data_keyboard,
                NoteKind.FUZZY to text.released_data_fuzzy,
                NoteKind.SHUANGPIN to text.released_data_shuangpin,
                NoteKind.HELPCODE to text.released_data_helpcode,
                NoteKind.NINE_KEY_CUSTOM to text.released_data_nine_key_custom,
                NoteKind.NINE_KEY_SYMBOLS to text.released_data_nine_key_symbols,
                NoteKind.BROKEN_HELPCODE_PACK to text.released_data_broken_helpcode_pack
            ),
            R.string.released_gap_other to mapOf(
                NoteKind.REPLIES to text.released_data_replies,
                NoteKind.PLUGINS to text.released_data_plugins,
                NoteKind.MENTIONS to text.released_data_mentions,
                NoteKind.CLOCKS to text.released_data_clocks,
                NoteKind.VOICE_MODELS to text.released_data_voice_models,
                NoteKind.COLLECTIONS to text.released_data_collections,
                NoteKind.BROKEN_COLLECTION to text.released_data_broken_collection,
                NoteKind.PENDING_RESTORE to text.released_data_pending_restore,
                NoteKind.SNAPSHOT_REQUESTS to text.released_data_snapshot_requests,
                NoteKind.CORRUPT_BACKUP to text.released_data_corrupt_backup,
                NoteKind.OTHER_FILES to text.released_data_other_files,
                NoteKind.WEBDAV_UNUSED to text.released_data_webdav_unused,
                NoteKind.KEPT_OFF to NoteWording.KeptOff,
                NoteKind.PACKS_KEPT_OUT to text.released_data_packs_kept_out,
                NoteKind.BACKUP_PARTIAL to text.released_data_partial,
                NoteKind.EDITION_JAPANESE to text.released_data_japanese_words,
                NoteKind.EDITION_ZHUYIN to text.released_data_zhuyin_words,
                NoteKind.EDITION_VIETNAMESE to text.released_data_vietnamese,
                NoteKind.EDITION_TIBETAN to text.released_data_tibetan,
                NoteKind.AI_KEY_CARRIED to text.released_data_ai_key,
                NoteKind.LAYOUT_NEEDS_EDITING to text.released_data_layout_needs_editing,
                NoteKind.WEBDAV_REMOTE to text.released_data_webdav_remote,
                NoteKind.BUILTIN_WORDS to text.released_data_builtin_words,
                NoteKind.BACKUP_SKINS_BROUGHT to text.released_data_backup_skins_brought,
                NoteKind.TRANSLATION_ENTRIES to NoteWording.Unshown,
                NoteKind.PHRASES_CODED to NoteWording.Unshown,
                NoteKind.PHRASES_COMMON to NoteWording.Unshown,
                NoteKind.DISABLED_PHRASES to NoteWording.Unshown,
                NoteKind.SKINS_UNFINISHED to NoteWording.Unshown,
                NoteKind.PHRASE_POSITIONS to NoteWording.Unshown,
                NoteKind.RENAMED_SKINS to NoteWording.Unshown,
                NoteKind.RENAMED_THEME to NoteWording.Unshown
            )
        )

        val actual = NoteKind.values().groupBy { it.group }.mapValues { (_, kinds) ->
            kinds.associateWith { kind -> (kind.wording as? NoteWording.Message)?.text ?: kind.wording }
        }

        assertEquals(expected, actual)
    }
}

package app.msime.android.upgrade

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
}

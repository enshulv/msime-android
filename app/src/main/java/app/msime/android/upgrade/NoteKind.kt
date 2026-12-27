package app.msime.android.upgrade

import androidx.annotation.StringRes
import app.msime.android.R

private val IN_OTHER = R.string.released_gap_other
private val IN_SETTINGS = R.string.released_data_settings
private val IN_KEYS = R.string.released_gap_keys
private val IN_HABITS = R.string.released_gap_habits
private val IN_WORDS = R.string.released_data_words
private val IN_CLIPBOARD = R.string.released_data_clipboard
private val IN_LOOKS = R.string.released_gap_looks
private val IN_WORDBOOKS = R.string.released_gap_wordbooks
private val IN_COMMON = R.string.released_data_common
private val IN_STATISTICS = R.string.released_data_statistics
private val IN_PHRASES = R.string.released_data_phrases
private val IN_ACCOUNT = R.string.released_gap_account
private val IN_SERVICES = R.string.released_gap_services
private val IN_SCHEMES = R.string.released_gap_schemes

internal sealed interface NoteWording {
    class Detailed(@StringRes val text: Int) : NoteWording

    class Bare(@StringRes val text: Int) : NoteWording

    object StatisticsReset : NoteWording

    object KeptOff : NoteWording

    object Unshown : NoteWording
}

private fun detailed(@StringRes text: Int) = NoteWording.Detailed(text)

private fun bare(@StringRes text: Int) = NoteWording.Bare(text)

internal enum class NoteKind(
    val stored: String,
    val wording: NoteWording,
    @StringRes val group: Int,
    val blocksRemoval: Boolean
) {
    BROKEN_FILE("broken_file", detailed(R.string.released_data_broken_file), IN_SETTINGS, false),
    BROKEN_DEVICE_SETTINGS(
        "broken_file:android-settings.json",
        detailed(R.string.released_data_broken_device),
        IN_SETTINGS,
        false
    ),
    BROKEN_SKIN_LIBRARY(
        "broken_file:CustomSkins/library.json",
        detailed(R.string.released_data_broken_skins),
        IN_SETTINGS,
        true
    ),
    OLD_SETTINGS_UNREADABLE(
        "old_settings_unreadable",
        bare(R.string.released_data_old_settings_unreadable),
        IN_SETTINGS,
        false
    ),
    SECRET("secret", detailed(R.string.released_data_secret), IN_KEYS, false),
    SERVICE_KEY("service_key", detailed(R.string.released_data_service_key), IN_KEYS, false),
    CUSTOM_TRANSLATION("custom_translation", bare(R.string.released_data_custom_translation), IN_KEYS, false),
    AI_KEY_UNPLACED("ai_key_unplaced", bare(R.string.released_data_ai_key_unplaced), IN_KEYS, false),
    HABITS("habits", detailed(R.string.released_data_habits), IN_HABITS, false),
    RANKED_FAR("ranked_far", detailed(R.string.released_data_ranked_far), IN_HABITS, false),
    TYPO("typo", detailed(R.string.released_data_typo), IN_HABITS, false),
    SELECTION_COUNTS("selection_counts", detailed(R.string.released_data_selection_counts), IN_HABITS, false),
    WORDS_UNRANKED("words_unranked", detailed(R.string.released_data_words_unranked), IN_HABITS, false),
    WORDS_SKIPPED("words_skipped", detailed(R.string.released_data_words_skipped), IN_WORDS, false),
    SKIPPED("skipped", detailed(R.string.released_data_skipped), IN_WORDS, false),
    BATCH_SKIPPED("batch_skipped", detailed(R.string.released_data_batch_skipped), IN_WORDS, false),
    ENGLISH("english", detailed(R.string.released_data_english), IN_WORDS, false),
    CANTONESE("cantonese", detailed(R.string.released_data_cantonese), IN_WORDS, false),
    CLIPBOARD_WITHHELD("clipboard_withheld", detailed(R.string.released_data_clipboard_withheld), IN_CLIPBOARD, false),
    CLIPBOARD_OFF("clipboard_off", detailed(R.string.released_data_clipboard_off), IN_CLIPBOARD, false),
    CLIPBOARD_SKIPPED("clipboard_skipped", detailed(R.string.released_data_clipboard_skipped), IN_CLIPBOARD, false),
    CLIPBOARD_CATEGORIES(
        "clipboard_categories",
        detailed(R.string.released_data_clipboard_categories),
        IN_CLIPBOARD,
        false
    ),
    GUEST_CLIPBOARD("guest_clipboard", detailed(R.string.released_data_guest_clipboard), IN_CLIPBOARD, false),
    LOOKS("looks", bare(R.string.released_data_looks), IN_LOOKS, true),
    SKINS_SKIPPED("skins_skipped", detailed(R.string.released_data_skins_skipped), IN_LOOKS, true),
    IMPORTED_SKINS("imported_skins", detailed(R.string.released_data_imported_skins), IN_LOOKS, true),
    BACKUP_SKINS("backup_skins", detailed(R.string.released_data_backup_skins), IN_LOOKS, false),
    WORDBOOKS("wordbooks", detailed(R.string.released_data_wordbooks), IN_WORDBOOKS, true),
    PROGRESS("progress", detailed(R.string.released_data_progress), IN_WORDBOOKS, true),
    NOTES("notes", detailed(R.string.released_data_notes), IN_COMMON, false),
    CATEGORIES("categories", detailed(R.string.released_data_categories), IN_COMMON, false),
    STATISTICS("statistics", NoteWording.StatisticsReset, IN_STATISTICS, false),
    STATISTICS_AUTH("statistics_auth", bare(R.string.released_data_statistics_auth), IN_STATISTICS, false),
    SHUANGPIN_COPIES_OWED("shuangpin_copies_owed", bare(R.string.released_data_shuangpin_owed), IN_PHRASES, false),
    PHRASE_SLOTS("phrase_slots", detailed(R.string.released_data_phrase_slots), IN_PHRASES, false),
    POSITIONS_UNCONVERTED(
        "positions_unconverted",
        detailed(R.string.released_data_positions_unconverted),
        IN_PHRASES,
        false
    ),
    BROKEN_PHRASE_TABLE("broken_phrase_table", detailed(R.string.released_data_broken_phrase_table), IN_PHRASES, true),
    PACKS_OFF("packs_off", detailed(R.string.released_data_packs_off), IN_PHRASES, false),
    PHRASE_TABLES_MERGED(
        "phrase_tables_merged",
        detailed(R.string.released_data_phrase_tables_merged),
        IN_PHRASES,
        false
    ),
    ACCOUNT("account", bare(R.string.released_data_account), IN_ACCOUNT, false),
    GUEST_MODE("guest_mode", bare(R.string.released_data_guest_mode), IN_ACCOUNT, false),
    ASR("asr", detailed(R.string.released_data_asr), IN_SERVICES, false),
    POLISH("polish", detailed(R.string.released_data_polish), IN_SERVICES, false),
    FEATURE_TRANSLATION("feature:translation", detailed(R.string.released_data_translation), IN_SERVICES, false),
    FEATURE_AI("feature:ai", detailed(R.string.released_data_ai), IN_SERVICES, false),
    TRANSLATION_AI("translation_ai", bare(R.string.released_data_translation_ai), IN_SERVICES, false),
    SCHEME("scheme", detailed(R.string.released_data_scheme), IN_SCHEMES, false),
    KEYBOARD("keyboard", detailed(R.string.released_data_keyboard), IN_SCHEMES, false),
    FUZZY("fuzzy", detailed(R.string.released_data_fuzzy), IN_SCHEMES, false),
    SHUANGPIN("shuangpin", detailed(R.string.released_data_shuangpin), IN_SCHEMES, false),
    HELPCODE("helpcode", detailed(R.string.released_data_helpcode), IN_SCHEMES, false),
    NINE_KEY_CUSTOM("nine_key_custom", bare(R.string.released_data_nine_key_custom), IN_SCHEMES, false),
    NINE_KEY_SYMBOLS("nine_key_symbols", detailed(R.string.released_data_nine_key_symbols), IN_SCHEMES, false),
    BROKEN_HELPCODE_PACK(
        "broken_helpcode_pack",
        detailed(R.string.released_data_broken_helpcode_pack),
        IN_SCHEMES,
        false
    ),
    REPLIES("replies", detailed(R.string.released_data_replies), IN_OTHER, false),
    PLUGINS("plugins", detailed(R.string.released_data_plugins), IN_OTHER, false),
    MENTIONS("mentions", detailed(R.string.released_data_mentions), IN_OTHER, false),
    CLOCKS("clocks", bare(R.string.released_data_clocks), IN_OTHER, false),
    VOICE_MODELS("voice_models", detailed(R.string.released_data_voice_models), IN_OTHER, false),
    COLLECTIONS("collections", detailed(R.string.released_data_collections), IN_OTHER, true),
    BROKEN_COLLECTION("broken_collection", detailed(R.string.released_data_broken_collection), IN_OTHER, true),
    PENDING_RESTORE("pending_restore", detailed(R.string.released_data_pending_restore), IN_OTHER, false),
    SNAPSHOT_REQUESTS("snapshot_requests", bare(R.string.released_data_snapshot_requests), IN_OTHER, false),
    CORRUPT_BACKUP("corrupt_backup", detailed(R.string.released_data_corrupt_backup), IN_OTHER, false),
    OTHER_FILES("other_files", detailed(R.string.released_data_other_files), IN_OTHER, false),
    WEBDAV_UNUSED("webdav_unused", detailed(R.string.released_data_webdav_unused), IN_OTHER, false),
    KEPT_OFF("kept_off", NoteWording.KeptOff, IN_OTHER, false),
    BACKUP_PARTIAL("backup:partial", detailed(R.string.released_data_partial), IN_OTHER, false),
    EDITION_JAPANESE("edition:japanese", detailed(R.string.released_data_japanese_words), IN_OTHER, false),
    EDITION_ZHUYIN("edition:zhuyin", detailed(R.string.released_data_zhuyin_words), IN_OTHER, false),
    EDITION_VIETNAMESE("edition:vietnamese", detailed(R.string.released_data_vietnamese), IN_OTHER, false),
    EDITION_TIBETAN("edition:tibetan", detailed(R.string.released_data_tibetan), IN_OTHER, false),
    AI_KEY_CARRIED("ai_key_carried", bare(R.string.released_data_ai_key), IN_OTHER, false),
    LAYOUT_NEEDS_EDITING("layout_needs_editing", bare(R.string.released_data_layout_needs_editing), IN_OTHER, false),
    WEBDAV_REMOTE("webdav_remote", bare(R.string.released_data_webdav_remote), IN_OTHER, false),
    BUILTIN_WORDS("builtin_words", detailed(R.string.released_data_builtin_words), IN_OTHER, false),
    BACKUP_SKINS_BROUGHT(
        "backup_skins_brought",
        detailed(R.string.released_data_backup_skins_brought),
        IN_OTHER,
        false
    ),
    TRANSLATION_ENTRIES("translation_entries", NoteWording.Unshown, IN_OTHER, false),
    PHRASES_CODED("phrases_coded", NoteWording.Unshown, IN_OTHER, false),
    PHRASES_COMMON("phrases_common", NoteWording.Unshown, IN_OTHER, false),
    DISABLED_PHRASES("disabled_phrases", NoteWording.Unshown, IN_OTHER, true),
    SKINS_UNFINISHED("skins_unfinished", NoteWording.Unshown, IN_OTHER, true),
    PHRASE_POSITIONS("phrase_positions", NoteWording.Unshown, IN_OTHER, false),
    RENAMED_SKINS("skins", NoteWording.Unshown, IN_OTHER, false),
    RENAMED_THEME("theme", NoteWording.Unshown, IN_OTHER, false);

    companion object {
        private val byStored by lazy { values().associateBy { it.stored } }

        fun of(item: String): NoteKind? = byStored[item] ?: byStored[item.substringBefore(':')]
    }
}

internal data class Note(val kind: NoteKind, val detail: Any? = null) {
    val stored: String = if (detail == null) kind.stored else "${kind.stored}:$detail"
}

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
    class Message(@StringRes val text: Int, @StringRes val withOldDataGone: Int = text) : NoteWording

    object StatisticsReset : NoteWording

    object KeptOff : NoteWording

    object Unshown : NoteWording
}

private fun message(@StringRes text: Int, @StringRes withOldDataGone: Int = text) =
    NoteWording.Message(text, withOldDataGone)

internal enum class NoteKind(
    val stored: String,
    val wording: NoteWording,
    @StringRes val group: Int,
    val blocksRemoval: Boolean
) {
    BROKEN_FILE(
        "broken_file",
        message(
            R.string.released_data_broken_file,
            R.string.released_data_broken_file_gone
        ),
        IN_SETTINGS,
        false
    ),
    BROKEN_DEVICE_SETTINGS(
        "broken_file:android-settings.json",
        message(R.string.released_data_broken_device, R.string.released_data_broken_device_gone),
        IN_SETTINGS,
        false
    ),
    BROKEN_SKIN_LIBRARY(
        "broken_file:CustomSkins/library.json",
        message(R.string.released_data_broken_skins, R.string.released_data_broken_skins_gone),
        IN_SETTINGS,
        true
    ),
    OLD_SETTINGS_UNREADABLE(
        "old_settings_unreadable",
        message(R.string.released_data_old_settings_unreadable, R.string.released_data_old_settings_unreadable_gone),
        IN_SETTINGS,
        false
    ),
    SECRET("secret", message(R.string.released_data_secret), IN_KEYS, false),
    SERVICE_KEY("service_key", message(R.string.released_data_service_key), IN_KEYS, false),
    CUSTOM_TRANSLATION("custom_translation", message(R.string.released_data_custom_translation), IN_KEYS, false),
    AI_KEY_UNPLACED("ai_key_unplaced", message(R.string.released_data_ai_key_unplaced), IN_KEYS, false),
    HABITS("habits", message(R.string.released_data_habits), IN_HABITS, false),
    RANKED_FAR("ranked_far", message(R.string.released_data_ranked_far), IN_HABITS, false),
    TYPO("typo", message(R.string.released_data_typo), IN_HABITS, false),
    SELECTION_COUNTS("selection_counts", message(R.string.released_data_selection_counts), IN_HABITS, false),
    WORDS_UNRANKED("words_unranked", message(R.string.released_data_words_unranked), IN_HABITS, false),
    WORDS_SKIPPED("words_skipped", message(R.string.released_data_words_skipped), IN_WORDS, false),
    SKIPPED("skipped", message(R.string.released_data_skipped), IN_WORDS, false),
    BATCH_SKIPPED("batch_skipped", message(R.string.released_data_batch_skipped), IN_WORDS, false),
    ENGLISH("english", message(R.string.released_data_english), IN_WORDS, false),
    CANTONESE("cantonese", message(R.string.released_data_cantonese), IN_WORDS, false),
    CLIPBOARD_WITHHELD("clipboard_withheld", message(R.string.released_data_clipboard_withheld), IN_CLIPBOARD, false),
    CLIPBOARD_OFF("clipboard_off", message(R.string.released_data_clipboard_off), IN_CLIPBOARD, false),
    CLIPBOARD_SKIPPED("clipboard_skipped", message(R.string.released_data_clipboard_skipped), IN_CLIPBOARD, false),
    CLIPBOARD_CATEGORIES(
        "clipboard_categories",
        message(R.string.released_data_clipboard_categories),
        IN_CLIPBOARD,
        false
    ),
    GUEST_CLIPBOARD("guest_clipboard", message(R.string.released_data_guest_clipboard), IN_CLIPBOARD, false),
    LOOKS("looks", message(R.string.released_data_looks), IN_LOOKS, true),
    SKINS_SKIPPED("skins_skipped", message(R.string.released_data_skins_skipped), IN_LOOKS, true),
    IMPORTED_SKINS("imported_skins", message(R.string.released_data_imported_skins), IN_LOOKS, true),
    BACKUP_SKINS("backup_skins", message(R.string.released_data_backup_skins), IN_LOOKS, false),
    WORDBOOKS("wordbooks", message(R.string.released_data_wordbooks), IN_WORDBOOKS, true),
    PROGRESS("progress", message(R.string.released_data_progress), IN_WORDBOOKS, true),
    NOTES("notes", message(R.string.released_data_notes), IN_COMMON, false),
    CATEGORIES("categories", message(R.string.released_data_categories), IN_COMMON, false),
    STATISTICS("statistics", NoteWording.StatisticsReset, IN_STATISTICS, false),
    STATISTICS_AUTH("statistics_auth", message(R.string.released_data_statistics_auth), IN_STATISTICS, false),
    SHUANGPIN_COPIES_OWED(
        "shuangpin_copies_owed",
        message(
            R.string.released_data_shuangpin_owed,
            R.string.released_data_shuangpin_owed_gone
        ),
        IN_PHRASES,
        false
    ),
    PHRASE_SLOTS("phrase_slots", message(R.string.released_data_phrase_slots), IN_PHRASES, false),
    POSITIONS_UNCONVERTED(
        "positions_unconverted",
        message(R.string.released_data_positions_unconverted),
        IN_PHRASES,
        false
    ),
    BROKEN_PHRASE_TABLE(
        "broken_phrase_table",
        message(
            R.string.released_data_broken_phrase_table,
            R.string.released_data_broken_phrase_table_gone
        ),
        IN_PHRASES,
        true
    ),
    PACKS_OFF("packs_off", message(R.string.released_data_packs_off), IN_PHRASES, false),
    PHRASE_TABLES_MERGED(
        "phrase_tables_merged",
        message(R.string.released_data_phrase_tables_merged),
        IN_PHRASES,
        false
    ),
    ACCOUNT("account", message(R.string.released_data_account), IN_ACCOUNT, false),
    GUEST_MODE("guest_mode", message(R.string.released_data_guest_mode), IN_ACCOUNT, false),
    ASR("asr", message(R.string.released_data_asr), IN_SERVICES, false),
    POLISH("polish", message(R.string.released_data_polish), IN_SERVICES, false),
    FEATURE_TRANSLATION("feature:translation", message(R.string.released_data_translation), IN_SERVICES, false),
    FEATURE_AI("feature:ai", message(R.string.released_data_ai, R.string.released_data_ai_gone), IN_SERVICES, false),
    TRANSLATION_AI(
        "translation_ai",
        message(
            R.string.released_data_translation_ai,
            R.string.released_data_translation_ai_gone
        ),
        IN_SERVICES,
        false
    ),
    SCHEME("scheme", message(R.string.released_data_scheme), IN_SCHEMES, false),
    KEYBOARD("keyboard", message(R.string.released_data_keyboard), IN_SCHEMES, false),
    FUZZY("fuzzy", message(R.string.released_data_fuzzy), IN_SCHEMES, false),
    SHUANGPIN("shuangpin", message(R.string.released_data_shuangpin), IN_SCHEMES, false),
    HELPCODE("helpcode", message(R.string.released_data_helpcode), IN_SCHEMES, false),
    NINE_KEY_CUSTOM("nine_key_custom", message(R.string.released_data_nine_key_custom), IN_SCHEMES, false),
    NINE_KEY_SYMBOLS("nine_key_symbols", message(R.string.released_data_nine_key_symbols), IN_SCHEMES, false),
    BROKEN_HELPCODE_PACK(
        "broken_helpcode_pack",
        message(R.string.released_data_broken_helpcode_pack, R.string.released_data_broken_helpcode_pack_gone),
        IN_SCHEMES,
        false
    ),
    REPLIES("replies", message(R.string.released_data_replies), IN_OTHER, false),
    PLUGINS("plugins", message(R.string.released_data_plugins), IN_OTHER, false),
    MENTIONS("mentions", message(R.string.released_data_mentions), IN_OTHER, false),
    CLOCKS("clocks", message(R.string.released_data_clocks), IN_OTHER, false),
    VOICE_MODELS("voice_models", message(R.string.released_data_voice_models), IN_OTHER, false),
    COLLECTIONS("collections", message(R.string.released_data_collections), IN_OTHER, true),
    BROKEN_COLLECTION("broken_collection", message(R.string.released_data_broken_collection), IN_OTHER, true),
    PENDING_RESTORE("pending_restore", message(R.string.released_data_pending_restore), IN_OTHER, false),
    SNAPSHOT_REQUESTS("snapshot_requests", message(R.string.released_data_snapshot_requests), IN_OTHER, false),
    CORRUPT_BACKUP("corrupt_backup", message(R.string.released_data_corrupt_backup), IN_OTHER, false),
    OTHER_FILES("other_files", message(R.string.released_data_other_files), IN_OTHER, false),
    WEBDAV_UNUSED("webdav_unused", message(R.string.released_data_webdav_unused), IN_OTHER, false),
    KEPT_OFF("kept_off", NoteWording.KeptOff, IN_OTHER, false),
    PACKS_KEPT_OUT(
        "packs_kept_out",
        message(
            R.string.released_data_packs_kept_out,
            R.string.released_data_packs_kept_out_gone
        ),
        IN_OTHER,
        false
    ),
    BACKUP_PARTIAL("backup:partial", message(R.string.released_data_partial), IN_OTHER, false),
    EDITION_JAPANESE("edition:japanese", message(R.string.released_data_japanese_words), IN_OTHER, false),
    EDITION_ZHUYIN("edition:zhuyin", message(R.string.released_data_zhuyin_words), IN_OTHER, false),
    EDITION_VIETNAMESE("edition:vietnamese", message(R.string.released_data_vietnamese), IN_OTHER, false),
    EDITION_TIBETAN("edition:tibetan", message(R.string.released_data_tibetan), IN_OTHER, false),
    AI_KEY_CARRIED("ai_key_carried", message(R.string.released_data_ai_key), IN_OTHER, false),
    LAYOUT_NEEDS_EDITING("layout_needs_editing", message(R.string.released_data_layout_needs_editing), IN_OTHER, false),
    WEBDAV_REMOTE("webdav_remote", message(R.string.released_data_webdav_remote), IN_OTHER, false),
    BUILTIN_WORDS("builtin_words", message(R.string.released_data_builtin_words), IN_OTHER, false),
    BACKUP_SKINS_BROUGHT(
        "backup_skins_brought",
        message(R.string.released_data_backup_skins_brought),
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

        fun keepsOldData(item: String): Boolean = of(item)?.blocksRemoval != false

        fun isShown(item: String): Boolean = of(item)?.wording != NoteWording.Unshown || keepsOldData(item)
    }
}

internal data class Note(val kind: NoteKind, val detail: Any? = null) {
    val stored: String = if (detail == null) kind.stored else "${kind.stored}:$detail"
}

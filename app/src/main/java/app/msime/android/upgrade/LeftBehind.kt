package app.msime.android.upgrade

import android.database.sqlite.SQLiteDatabase
import app.msime.android.packs.PackKind
import app.msime.android.settings.MAX_OWN_FILE_JSON_ELEMENTS
import app.msime.android.settings.boundedJson
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

private const val UNCOUNTED = "?"
private val HABIT_TABLES = listOf("pick_transitions", "personal_bigram", "personal_trigram")
private val TYPO_TABLES = listOf(
    "pinyin_typo_counts",
    "shuangpin_typo_counts",
    "pinyin_autocorrect_suppressions",
    "shuangpin_autocorrect_suppressions"
)
private val RESET_STATISTICS = listOf(
    "selections",
    "sources",
    "longestRun",
    "achievements",
    "dailyVoiceMs",
    "skinsTried",
    "efficiency",
    "dailyKeyLanguages",
    "dailyKeys"
)
internal const val SETTINGS_UNREADABLE = "old_settings_unreadable"
private val FROM_SETTINGS = setOf("looks", "custom_translation", "nine_key_symbols", "nine_key_custom")
private val MOVED_PLUGINS = PackKind.values().map { it.id }.toSet()
private val DEVICE_SYMBOL_LISTS = listOf(
    "platform.android.nine_key_symbols" to "， 。 ？",
    "platform.android.nine_key_digit_symbols" to "+ - * / = % ( ) : @ ， 。 ？ ！"
)
private val SYMBOL_LISTS = listOf("touch_nine_key_sidebar_symbols", "touch_nine_key_digit_sidebar_symbols")
private val CANDIDATE_LOOKS = listOf("candidate_skin", "candidate_skin_dark", "candidate_colors")
private const val DEFAULT_APP_THEME = "siji"

private val NOT_YET_BROUGHT_OVER = setOf(
    "looks",
    "skins_skipped",
    BROKEN_LIBRARY,
    "skins_unfinished",
    "imported_skins",
    "disabled_phrases",
    "collections",
    "broken_collection",
    "broken_phrase_table",
    "wordbooks",
    "progress",
    "replies"
)

internal fun anyNotYetBroughtOver(items: List<String>): Boolean =
    items.any { it in NOT_YET_BROUGHT_OVER || it.substringBefore(':') in NOT_YET_BROUGHT_OVER }

private val OLD_DIRECTORIES = listOf("bootstrap", "MSIME", "clipboard-visitor", "voice-models")
private val CARRIED = listOf(
    "bootstrap/state/user/msime_user.db(-wal|-journal)?",
    "bootstrap/state/PersonalDictionary/sync.json",
    "bootstrap/state/DictionaryCollections/.*",
    "bootstrap/state/(CommonPhrases|preferences|android-settings|keyboard-feedback|typing-statistics)\\.json",
    "bootstrap/(state|resources)/helpcodes/custom/.*",
    "bootstrap/state/plugins/(${MOVED_PLUGINS.joinToString("|")})/.*",
    "bootstrap/state/CommonPhrases\\.seeded",
    "bootstrap/state/user/custom_translations\\.txt",
    "MSIME/clipboard_history\\.json",
    "bootstrap/state/CustomSkins/library\\.json"
)
private val LISTED = listOf(
    "bootstrap/state/(vocabulary-wordbooks|CustomSkins|skins|plugins|dictionary-snapshots)/.*",
    "bootstrap/state/(vocabulary-progress|WorldClock)\\.json",
    "bootstrap/state/pending-(learning|habits)-merge[^/]*\\.ndjson",
    "bootstrap/state/user/msime_user\\.db\\.corrupt-[^/]*",
    "bootstrap/state/user/\\.msime_user\\.db\\.(backup|reset)\\.[^/]*",
    "bootstrap/state/preferences\\.json\\.corrupt-[^/]*",
    "MSIME/clipboard_history\\.json\\.categories\\.json",
    "clipboard-visitor/MSIME/clipboard_history\\.json",
    "voice-models/[^/]+/.*"
)
private val REBUILDABLE = listOf(
    "bootstrap/(offline-glosses|language-dictionaries|wordbooks|resources)/.*",
    "bootstrap/state/(user/)?(dictionaries)/.*",
    "bootstrap/state/(dictionary-updates|resource-packs|dictionary-snapshot-staging|telemetry-crashes|cloud-sync)/.*",
    "bootstrap/state/(community-skins|notices|update-check|typing-statistics-upload|KeyboardSkinTrial)\\.json",
    "bootstrap/state/telemetry[^/]*\\.json",
    "bootstrap/state/(dictionary-sync-state|settings-sync-state|settings-sync-schedule|settings-sync-pending)",
    "bootstrap/state/cloud-clipboard-[^/]*-state",
    "bootstrap/state/user/user-words-state\\.json",
    "bootstrap/state/(user/)?translation-glosses\\.db",
    "(.*/)?([^/]*\\.(lock|tmp|pending|incoming|staging|removing)|\\.msime-[^/]*)(/.*)?",
    "(.*/)?[^/]*-shm"
)
private val ACCOUNTED = (CARRIED + LISTED + REBUILDABLE).map(::Regex)

private val KNOWN_DICTIONARIES = setOf("pinyin", "wubi", "wubi98", "wubixsj", "quick", "english", "cantonese")

internal class LeftBehind(
    private val legacy: LegacyData,
    private val files: File,
    private val scratch: File,
    private val released: (String) -> Map<String, *>
) {
    private val state = File(files, "bootstrap/state")

    fun items(): List<String> {
        val found = vocabulary() + appearance() + additions() + journal() + phrases() + services() + usage() +
            leftovers()
        if (runCatching { legacy.preferences() }.isSuccess) return found
        return found.filterNot { it.substringBefore(':') in FROM_SETTINGS } + SETTINGS_UNREADABLE
    }

    fun content(): List<String> = vocabulary() + appearance() + additions() + phrases() +
        listOfNotNull("looks:$UNCOUNTED".takeIf { runCatching { legacy.androidSettings() }.isFailure })

    private fun vocabulary(): List<String> = counted("wordbooks") {
        File(state, "vocabulary-wordbooks").listFiles().orEmpty()
            .count { it.isFile && it.name.endsWith(".json") && it.name != "index.json" }
    } + counted("progress") {
        val books = objectIn(File(state, "vocabulary-progress.json"))?.group("cards")
        books?.keys()?.asSequence()?.sumOf { books.group(it).length() } ?: 0
    }

    private fun appearance(): List<String> = flagged("looks") {
        val custom = legacy.preferences().group("custom_theme")
        CANDIDATE_LOOKS.any { filled(custom.opt(it)) } ||
            runCatching { legacy.androidSettings().text("general.app_theme", DEFAULT_APP_THEME) }
                .getOrDefault(DEFAULT_APP_THEME) != DEFAULT_APP_THEME
    } + counted("imported_skins") {
        File(state, "skins").listFiles().orEmpty().count { it.isDirectory }
    }

    private fun additions(): List<String> = counted("replies") {
        arrayIn(File(files, "CommunityLibrary.json")).objects().count { it.text("kind", "") == "reply" }
    } + counted("plugins") {
        File(state, "plugins").walk().maxDepth(3).count {
            it.name == "plugin.toml" && it.parentFile?.parentFile?.name !in MOVED_PLUGINS
        }
    } + counted("mentions") {
        objectIn(File(state, "plugins/mentions.json"))?.optJSONArray("entries")?.length() ?: 0
    } + flagged("clocks") {
        File(state, "WorldClock.json").isFile
    } + counted("voice_models") {
        File(files, "voice-models").listFiles().orEmpty().count { it.isDirectory }
    }

    private fun journal(): List<String> {
        if (!legacy.journal.isFile) return emptyList()
        return try {
            readingCopy(legacy.journal, scratch) { database ->
                counted("habits") { database.rows(HABIT_TABLES) } + counted("typo") { database.rows(TYPO_TABLES) } +
                    counted("selection_counts") { database.rows(listOf("candidate_selection_state")) } +
                    counted("phrase_slots") { database.rows(listOf("quick_phrase_slots")) } +
                    counted("skipped") {
                        database.operations().count { it.dictionary !in KNOWN_DICTIONARIES }
                    } + counted("cantonese") {
                        database.operations().count { it.dictionary == "cantonese" && !it.deleted }
                    } + counted("english") {
                        database.operations()
                            .count { it.dictionary == "english" && !it.deleted && !it.userInserted }
                    }
            }
        } catch (error: Throwable) {
            listOf("habits:$UNCOUNTED")
        }
    }

    private fun phrases(): List<String> = counted("notes") {
        objectIn(legacy.commonPhrases)?.optJSONArray("phrases").objects().count { it.text("note", "").isNotEmpty() }
    } + counted("categories") {
        objectIn(legacy.commonPhrases)?.optJSONArray("categories").objects().size
    } + counted("collections") {
        objectIn(legacy.collections)?.optJSONArray("collections").objects()
            .count { it.opt("enabled") == false && it.optString("kind") != "pinyin" }
    }

    private fun services(): List<String> = counted("custom_translation") {
        if (legacy.preferences().group("custom_translation").text("api_key", "").isEmpty()) 0 else 1
    } + counted("nine_key_symbols") {
        customSymbolLists()
    } + flagged("nine_key_custom") {
        filled(legacy.preferences().opt("nine_key_shuangpin_custom_profile"))
    }

    private fun customSymbolLists(): Int {
        val android = runCatching { legacy.androidSettings() }.getOrDefault(JSONObject())
        val preferences = legacy.preferences()
        return DEVICE_SYMBOL_LISTS.count { (name, factory) ->
            val symbols = android.text(name, "").split(' ').filter { it.isNotEmpty() }
            symbols.isNotEmpty() && symbols != factory.split(' ')
        } +
            SYMBOL_LISTS.count { filled(preferences.opt(it)) }
    }

    private fun usage(): List<String> = guestClipboard() + statistics() + flagged("account") {
        released("msime_account_session_v2").isNotEmpty()
    } + flagged("guest_mode") {
        released("android-clipboard-mode")["visitor"] == true
    } + flagged("statistics_auth") {
        released("statistics-authentication")["enabled"] == true
    }

    private fun guestClipboard(): List<String> = counted("guest_clipboard") {
        val file = File(files, "clipboard-visitor/MSIME/clipboard_history.json")
        if (file.isFile) clipboardEntries(file.readText()).size else 0
    } + counted("clipboard_categories") {
        arrayIn(File(files, "MSIME/clipboard_history.json.categories.json"))?.length() ?: 0
    }

    private fun statistics(): List<String> = try {
        val old = objectIn(legacy.statistics)
        val names = if (old == null) {
            emptyList()
        } else {
            val detail = old.group("detail")
            RESET_STATISTICS.filter { filled(old.opt(it)) || filled(detail.opt(it)) }
        }
        if (names.isEmpty()) emptyList() else listOf("statistics:" + names.joinToString(","))
    } catch (error: Throwable) {
        listOf("statistics:$UNCOUNTED")
    }

    private fun leftovers(): List<String> = counted("pending_restore") {
        state.listFiles().orEmpty().count {
            it.name.startsWith("pending-learning-merge") || it.name == "pending-habits-merge.ndjson"
        }
    } + flagged("snapshot_requests") {
        !File(state, "dictionary-snapshots").listFiles().isNullOrEmpty()
    } + counted("corrupt_backup") {
        val journals = File(state, "user").listFiles().orEmpty().count {
            it.name.startsWith("msime_user.db.corrupt-") || it.name.startsWith(".msime_user.db.backup.") ||
                it.name.startsWith(".msime_user.db.reset.")
        }
        journals + state.listFiles().orEmpty().count { it.name.startsWith("preferences.json.corrupt-") }
    } + counted("other_files") {
        OLD_DIRECTORIES.sumOf { directory ->
            File(files, directory).walk().filter { it.isFile }.count { file ->
                val path = file.relativeTo(files).invariantSeparatorsPath
                ACCOUNTED.none { it.matches(path) }
            }
        }
    }

    private fun counted(kind: String, count: () -> Int): List<String> = try {
        val found = count()
        if (found > 0) listOf("$kind:$found") else emptyList()
    } catch (error: Throwable) {
        listOf("$kind:$UNCOUNTED")
    }

    private fun flagged(kind: String, present: () -> Boolean): List<String> = try {
        if (present()) listOf(kind) else emptyList()
    } catch (error: Throwable) {
        listOf("$kind:$UNCOUNTED")
    }

    private fun objectIn(file: File): JSONObject? =
        if (file.isFile) JSONObject(boundedJson(file.readText(), MAX_OWN_FILE_JSON_ELEMENTS)) else null

    private fun arrayIn(file: File): JSONArray? =
        if (file.isFile) JSONArray(boundedJson(file.readText(), MAX_OWN_FILE_JSON_ELEMENTS)) else null

    private fun filled(value: Any?): Boolean = when (value) {
        null, JSONObject.NULL -> false
        is JSONObject -> value.keys().asSequence().any { filled(value.opt(it)) }
        is JSONArray -> value.length() > 0
        is Number -> value.toLong() != 0L
        is String -> value.isNotEmpty()
        is Boolean -> value
        else -> true
    }

    private fun SQLiteDatabase.rows(tables: List<String>): Int = tables.sumOf { table ->
        if (columns(table).isEmpty()) {
            0
        } else {
            rawQuery("SELECT COUNT(*) FROM $table", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }
        }
    }
}

private fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

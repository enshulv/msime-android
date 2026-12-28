package app.msime.android.upgrade

import app.msime.android.settings.MAX_OWN_FILE_JSON_ELEMENTS
import app.msime.android.settings.boundedJson
import java.io.File
import org.json.JSONObject

private const val FORMAT = 1
private val UNFINISHED = listOf(".incoming", ".removing")

internal class LegacyData(private val files: File) {
    private val state = File(files, "bootstrap/state")

    val journal = File(state, "user/msime_user.db")

    val commonPhrases = File(state, "CommonPhrases.json")

    val helpcodes = listOf(File(state, "helpcodes/custom"), File(files, "bootstrap/resources/helpcodes/custom"))

    val commonSeeded = File(state, "CommonPhrases.seeded")

    val plugins = File(state, "plugins")

    val phraseTables = File(state, "plugins/phrase_table")

    val helpcodePacks = File(state, "plugins/helpcode")

    val pendingWords = File(state, "PersonalDictionary/sync.json")

    val pendingCollections = File(state, "DictionaryCollections/outbox.json")

    val translations = File(state, "user/custom_translations.txt")

    val clipboard = File(files, "MSIME/clipboard_history.json")

    val statistics = File(state, "typing-statistics.json")

    val skinLibrary = File(state, "CustomSkins/library.json")

    val collections = File(state, "DictionaryCollections/index.json")

    fun present(): Boolean = File(files, "runtime-options.json").exists() || state.isDirectory

    fun preferences(): JSONObject {
        val file = read(File(state, "preferences.json")) ?: return JSONObject()
        check(file.getInt("format_version") == FORMAT)
        return file.getJSONObject("preferences")
    }

    fun readable(): Boolean = runCatching { preferences() }.isSuccess

    fun androidSettings(): JSONObject =
        read(File(state, "android-settings.json"))?.getJSONObject("settings") ?: JSONObject()

    fun feedback(): JSONObject = read(File(state, "keyboard-feedback.json")) ?: JSONObject()

    fun lexicon(): File? = generation()?.let { File(it, "msime-pinyin.db") }?.takeIf { it.isFile }

    private fun read(file: File): JSONObject? =
        if (file.isFile) JSONObject(boundedJson(file.readText(), MAX_OWN_FILE_JSON_ELEMENTS)) else null

    private fun generation(): File? {
        val generations = File(state, "user/dictionaries")
        val configured = runCatching { read(File(files, "runtime-options.json"))?.optString("dictionaries") }
            .getOrNull()
            ?.trimEnd('/')
            ?.substringAfterLast('/')
        if (!configured.isNullOrEmpty() && File(generations, configured).isDirectory) {
            return File(generations, configured)
        }
        return generations.listFiles().orEmpty()
            .filter { directory -> directory.isDirectory && UNFINISHED.none { directory.name.endsWith(it) } }
            .maxByOrNull { it.lastModified() }
    }
}

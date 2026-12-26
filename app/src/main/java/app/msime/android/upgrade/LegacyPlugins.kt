package app.msime.android.upgrade

import app.msime.android.data.custom.CustomName
import java.io.File
import org.json.JSONObject

private const val MANIFEST = "plugin.toml"
private const val SCHEMA = 1L
private const val PHRASE_TABLE = "phrase_table"
private const val LARGEST_MANIFEST = 256 * 1024
private const val MOST_PHRASES = 2000
private const val LONGEST_TEXT = 199
private const val MOST_ENABLED = 16
private val CODE = Regex("[a-z]{1,32}")
private val POSITIONS = 1L..100L

internal class Phrase(val code: String, val text: String, val placed: Boolean)

internal class PhraseTable(val id: String, val name: String, val phrases: List<Phrase>)

internal class PhraseTables(val enabled: List<PhraseTable>, val disabled: List<PhraseTable>, val broken: Int)

internal fun readPhraseTables(directory: File, preferences: JSONObject): PhraseTables {
    val listed = preferences.group("plugins").optJSONArray("phrase_tables")
    val order = (0 until (listed?.length() ?: 0)).map { listed!!.optString(it) }.distinct().take(MOST_ENABLED)
    val found = packs(directory)
    val tables = found.mapNotNull { pack -> runCatching { phraseTable(pack) }.getOrNull() }.associateBy { it.id }
    return PhraseTables(
        enabled = order.mapNotNull(tables::get),
        disabled = tables.values.filter { it.id !in order }.sortedBy { it.id },
        broken = found.size - tables.size
    )
}

internal fun copyHelpcodePacks(directory: File, target: File): Int = packs(directory).count { pack ->
    val table = runCatching { helpcodeData(pack) }.getOrNull() ?: return@count true
    val destination = File(target, "${pack.name}.txt")
    if (!destination.exists()) copyWhole(table, destination)
    false
}

private fun packs(directory: File): List<File> = directory.listFiles().orEmpty()
    .filter { it.isDirectory && !it.name.startsWith(".") && File(it, MANIFEST).isFile }
    .sortedBy { it.name }

private fun manifest(pack: File): Map<*, *> {
    val file = File(pack, MANIFEST)
    require(file.length() <= LARGEST_MANIFEST)
    return parseToml(file.readText())
}

private fun phraseTable(pack: File): PhraseTable {
    val manifest = manifest(pack)
    require(manifest["schema_version"] == SCHEMA && manifest["kind"] == PHRASE_TABLE)
    val rows = manifest["phrases"] as? List<*> ?: emptyList<Any>()
    require(rows.size <= MOST_PHRASES)
    return PhraseTable(pack.name, manifest["name"] as? String ?: pack.name, rows.map(::phrase))
}

private fun phrase(row: Any?): Phrase {
    val fields = row as Map<*, *>
    val code = fields["key"] as String
    val text = fields["text"] as String
    val position = fields["position"]
    require(CODE.matches(code))
    require(text.isNotBlank() && text.length <= LONGEST_TEXT && text.none { it.isISOControl() })
    require(position == null || position in POSITIONS)
    return Phrase(code, text, position != null)
}

private fun helpcodeData(pack: File): File {
    require(CustomName.valid(pack.name))
    val name = (manifest(pack)["helpcode"] as Map<*, *>)["table"] as String
    require(CustomName.valid(name))
    return File(pack, name).also { require(it.isFile) }
}

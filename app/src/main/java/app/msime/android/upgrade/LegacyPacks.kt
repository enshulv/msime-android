package app.msime.android.upgrade

import app.msime.android.packs.DEFAULT_SOUND
import app.msime.android.packs.LegacyChoice
import app.msime.android.packs.PackContent
import app.msime.android.packs.PackKind
import app.msime.android.packs.PackManifest
import app.msime.android.packs.PackPhrase
import app.msime.android.packs.PackStore
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

private const val MOST_TABLES_ON = 16

internal class LegacyPhraseTables(val enabled: List<PackPhrase>, val broken: Int)

internal fun readPhraseTables(directory: File, preferences: JSONObject): LegacyPhraseTables {
    val found = directory.listFiles().orEmpty()
        .filter { it.isDirectory && !it.name.startsWith(".") && File(it, "plugin.toml").isFile }
    val tables = found.mapNotNull { folder -> phraseList(folder)?.let { folder.name to it } }.toMap()
    val order = strings(preferences.group("plugins").optJSONArray("phrase_tables")).take(MOST_TABLES_ON)
    return LegacyPhraseTables(order.flatMap { tables[it].orEmpty() }, found.size - tables.size)
}

private fun phraseList(folder: File): List<PackPhrase>? = runCatching {
    val pack = PackManifest.read(folder)
    (pack.content as? PackContent.PhraseList)?.phrases?.takeIf { pack.id == folder.name }
}.getOrNull()

internal class PacksArrival(val switchable: Int, val tablesWereOn: Int)

private val SWITCHABLE_KINDS =
    listOf(PackKind.SYMBOL_SET, PackKind.PHRASE_TABLE, PackKind.COMMAND_TABLE, PackKind.SOUND)

internal fun bringPacks(legacy: LegacyData, files: File, unsorted: Boolean, merged: Boolean): PacksArrival {
    val store = PackStore.at(files)
    val released = if (unsorted) null else packChoice(legacy.preferences())
    val choice = when {
        released == null -> LegacyChoice(emptyMap(), emptyList(), showSymbolSets = false)
        merged -> LegacyChoice(released.enabled - PackKind.PHRASE_TABLE, released.order)
        else -> released
    }
    store.adopt(legacy.plugins, choice)
    val switchable = SWITCHABLE_KINDS.sumOf { store.installed(it).size }
    val wereOn = released?.enabled?.get(PackKind.PHRASE_TABLE).orEmpty()
    return PacksArrival(switchable, store.installed(PackKind.PHRASE_TABLE).count { it.id in wereOn })
}

private fun packChoice(preferences: JSONObject): LegacyChoice {
    val plugins = preferences.group("plugins")
    val sound = plugins.group("key_sound").text("pack", "").ifEmpty { DEFAULT_SOUND }
    return LegacyChoice(
        enabled = mapOf(
            PackKind.PHRASE_TABLE to strings(plugins.optJSONArray("phrase_tables")),
            PackKind.COMMAND_TABLE to strings(plugins.optJSONArray("command_tables")),
            PackKind.SOUND to listOf(sound)
        ),
        order = strings(plugins.optJSONArray("plugin_order"))
    )
}

private fun strings(array: JSONArray?): List<String> =
    (0 until (array?.length() ?: 0)).map { array!!.optString(it) }.distinct()

internal fun packsOnlyThere(legacy: LegacyData, files: File): List<File> {
    val store = PackStore.at(files)
    return legacy.plugins.listFiles().orEmpty().filter { it.isDirectory }.flatMap { kind ->
        val known = isPackKind(kind)
        kind.listFiles().orEmpty().filter {
            it.isDirectory && !it.name.startsWith(".") && (known || File(it, "plugin.toml").isFile) &&
                !store.accountedFor(kind.name, it.name)
        }
    }
}

internal fun isPackKind(directory: File): Boolean = PackKind.values().any { it.id == directory.name }

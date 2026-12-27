package app.msime.android.upgrade

import app.msime.android.data.custom.helpcodeTables
import app.msime.android.packs.DEFAULT_SOUND
import app.msime.android.packs.Enabling
import app.msime.android.packs.LegacyChoice
import app.msime.android.packs.PackContent
import app.msime.android.packs.PackKind
import app.msime.android.packs.PackManifest
import app.msime.android.packs.PackPhrase
import app.msime.android.packs.PackStore
import java.io.File
import java.nio.file.Files
import org.json.JSONArray
import org.json.JSONObject

internal class LegacyPhraseTables(val enabled: List<PackPhrase>, val broken: Int)

internal fun readPhraseTables(directory: File, preferences: JSONObject): LegacyPhraseTables {
    val found = directory.listFiles().orEmpty()
        .filter { it.isDirectory && !it.name.startsWith(".") && File(it, "plugin.toml").isFile }
    val tables = found.mapNotNull { folder -> phraseList(folder)?.let { folder.name to it } }.toMap()
    val order = strings(
        preferences.group("plugins").optJSONArray("phrase_tables")
    ).take(requireNotNull(PackKind.PHRASE_TABLE.enabling.mostOn))
    return LegacyPhraseTables(order.flatMap { tables[it].orEmpty() }, found.size - tables.size)
}

private fun phraseList(folder: File): List<PackPhrase>? = runCatching {
    val pack = PackManifest.read(folder)
    (pack.content as? PackContent.PhraseList)?.phrases?.takeIf { pack.id == folder.name }
}.getOrNull()

internal class PacksArrival(val switchable: Int, val tablesWereOn: Int)

internal fun bringPacks(legacy: LegacyData, files: File, unsorted: Boolean, merged: Boolean): PacksArrival {
    val store = PackStore.at(files)
    val released = if (unsorted) null else packChoice(legacy.preferences())
    val choice = when {
        released == null -> LegacyChoice(emptyMap(), emptyList(), showSymbolSets = false)
        merged -> LegacyChoice(released.enabled - PackKind.PHRASE_TABLE, released.order)
        else -> released
    }
    store.adopt(legacy.plugins, choice)
    val switchable = PackKind.values().filter { it.enabling != Enabling.NEVER }.sumOf { store.installed(it).size }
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

internal fun packsNotHeldHere(legacy: LegacyData, files: File): Int {
    val store = PackStore.at(files)
    val codeTables = helpcodeTables(files)
    return PackKind.values().sumOf { kind ->
        File(legacy.plugins, kind.id).listFiles().orEmpty()
            .filter { it.isDirectory && !it.name.startsWith(".") }
            .count { old ->
                val asPack = sameContent(old, store.directory(kind, old.name))
                val asTable = kind == PackKind.HELPCODE && runCatching {
                    codeTables.export(old.name)?.contentEquals(helpcodeData(old).readBytes()) == true
                }.getOrDefault(false)
                !asPack && !asTable
            }
    }
}

private fun sameContent(old: File, here: File): Boolean = runCatching {
    val wanted = contentOf(old)
    val held = contentOf(here)
    wanted.keys == held.keys && wanted.all { (path, file) -> file.readBytes().contentEquals(held[path]?.readBytes()) }
}.getOrDefault(false)

private fun contentOf(directory: File): Map<String, File> = directory.walk()
    .onEnter { !Files.isSymbolicLink(it.toPath()) }
    .filter { it.isFile && !Files.isSymbolicLink(it.toPath()) }
    .associateBy { it.relativeTo(directory).invariantSeparatorsPath }

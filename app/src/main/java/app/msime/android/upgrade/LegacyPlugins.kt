package app.msime.android.upgrade

import app.msime.android.data.custom.CustomName
import app.msime.android.data.custom.HelpcodeLibrary
import app.msime.android.packs.Pack
import app.msime.android.packs.PackContent
import app.msime.android.packs.PackStore
import app.msime.android.packs.parseToml
import java.io.File

private const val MANIFEST = "plugin.toml"
private const val LARGEST_MANIFEST = 256 * 1024
internal fun chosenHelpcodePacks(legacy: LegacyData): Set<String>? = runCatching {
    val plugins = legacy.preferences().group("plugins")
    listOf("helpcode_pack_quanpin", "helpcode_pack_shuangpin").map { plugins.text(it, "") }.toSet()
}.getOrNull()

internal fun copyHelpcodePacks(directory: File, library: HelpcodeLibrary): Int = packs(directory).count { pack ->
    val table = runCatching { helpcodeData(pack) }.getOrNull() ?: return@count true
    library.adopt(pack.name, table.readBytes()) { to, bytes -> writeWholeDurably(to, bytes) }
    false
}

internal fun storedTable(store: PackStore, pack: Pack): ByteArray =
    File(store.directory(pack.kind, pack.id), (pack.content as PackContent.Helpcode).table).readBytes()

private fun packs(directory: File): List<File> = directory.listFiles().orEmpty()
    .filter { it.isDirectory && !it.name.startsWith(".") && File(it, MANIFEST).isFile }
    .sortedBy { it.name }

private fun manifest(pack: File): Map<*, *> {
    val file = File(pack, MANIFEST)
    require(file.length() <= LARGEST_MANIFEST)
    return parseToml(file.readText())
}

internal fun helpcodeData(pack: File): File {
    require(CustomName.valid(pack.name))
    val name = (manifest(pack)["helpcode"] as Map<*, *>)["table"] as String
    require(CustomName.valid(name))
    return File(pack, name).also { require(it.isFile) }
}

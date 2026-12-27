package app.msime.android.upgrade

import app.msime.android.data.custom.CustomName
import app.msime.android.packs.parseToml
import java.io.File

private const val MANIFEST = "plugin.toml"
private const val LARGEST_MANIFEST = 256 * 1024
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

private fun helpcodeData(pack: File): File {
    require(CustomName.valid(pack.name))
    val name = (manifest(pack)["helpcode"] as Map<*, *>)["table"] as String
    require(CustomName.valid(name))
    return File(pack, name).also { require(it.isFile) }
}

package app.msime.android.data

import java.io.File
import java.io.IOException
import java.io.InputStream

class AssetSync(private val list: (folder: String) -> List<String>, private val open: (path: String) -> InputStream) {
    fun install(root: File, stamp: String): Boolean {
        val marker = File(root, "$DICTIONARIES/$MARKER")
        return try {
            val shipped = listOf(DICTIONARIES, HELPCODES, CONVERSIONS).associateWith(list)
            if (!isCurrent(root, marker, stamp, shipped)) {
                marker.delete()
                removeRetired(File(root, DICTIONARIES), shipped.getValue(DICTIONARIES))
                shipped.forEach { (folder, names) -> copyAll(root, folder, names) }
                replace(marker) { it.write(stamp.toByteArray()) }
            }
            true
        } catch (e: IOException) {
            false
        }
    }

    private fun isCurrent(root: File, marker: File, stamp: String, shipped: Map<String, List<String>>): Boolean =
        marker.isFile &&
            marker.readText() == stamp &&
            shipped.all { (folder, names) -> names.all { File(root, "$folder/$it").isFile } }

    private fun removeRetired(folder: File, shipped: List<String>) {
        folder.listFiles().orEmpty().filter { it.name !in shipped }.forEach { it.delete() }
    }

    private fun copyAll(root: File, folder: String, names: List<String>) {
        for (name in names) {
            replace(File(root, "$folder/$name")) { output ->
                open("$folder/$name").use { it.copyTo(output, BUFFER_BYTES) }
            }
        }
    }

    private fun replace(target: File, write: (java.io.OutputStream) -> Unit) {
        target.parentFile?.mkdirs()
        val temporary = File(target.parentFile, "${target.name}.tmp")
        try {
            temporary.outputStream().use {
                write(it)
                it.fd.sync()
            }
            if (!temporary.renameTo(target)) throw IOException("cannot replace ${target.name}")
        } finally {
            temporary.delete()
        }
    }

    private companion object {
        const val DICTIONARIES = "dict"
        const val HELPCODES = "helpcode"
        const val CONVERSIONS = "opencc"
        const val MARKER = ".version"
        const val BUFFER_BYTES = 64 * 1024
    }
}

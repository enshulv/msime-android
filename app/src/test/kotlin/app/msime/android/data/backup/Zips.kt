package app.msime.android.data.backup

import java.io.File
import java.nio.file.Files
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject

fun scratch(): File = Files.createTempDirectory("backup").toFile()

fun File.put(path: String, text: String): File = resolve(path).apply {
    parentFile?.mkdirs()
    writeText(text)
}

fun crc(bytes: ByteArray): Long = CRC32().apply { update(bytes) }.value

fun manifest(entries: Map<String, String>, format: String = "metasequoia-user-data", version: Int = 1): String =
    JSONObject()
        .put("format", format)
        .put("version", version)
        .put(
            "items",
            JSONArray(
                entries.map { (path, text) ->
                    JSONObject().put("path", path).put("size", text.toByteArray().size)
                        .put("crc32", crc(text.toByteArray()))
                }
            )
        )
        .toString()

fun zip(entries: Map<String, String>, manifest: String? = manifest(entries)): File {
    val file = scratch().resolve("a.zip")
    ZipOutputStream(file.outputStream()).use { out ->
        val all = if (manifest == null) entries else mapOf("manifest.json" to manifest) + entries
        for ((name, text) in all) {
            out.putNextEntry(ZipEntry(name))
            out.write(text.toByteArray())
            out.closeEntry()
        }
    }
    return file
}

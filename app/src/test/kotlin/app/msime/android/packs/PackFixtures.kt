package app.msime.android.packs

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.Deflater

class ZipItem(
    val name: String,
    val content: ByteArray = ByteArray(0),
    val deflated: Boolean = false,
    val mode: Int = 0x8180,
    val declared: Long? = null
)

fun item(name: String, text: String) = ZipItem(name, text.toByteArray())

fun zipBytes(items: List<ZipItem>): ByteArray {
    val out = ByteArrayOutputStream()
    val central = ByteArrayOutputStream()
    for (item in items) {
        val name = item.name.toByteArray()
        val body = if (item.deflated) deflate(item.content) else item.content
        val method = if (item.deflated) 8 else 0
        val crc = CRC32().apply { update(item.content) }.value
        val size = item.declared ?: item.content.size.toLong()
        val offset = out.size().toLong()
        out.u32(0x04034b50)
        for (value in listOf(20, 0x800, method, 0, 0)) out.u16(value)
        out.u32(crc)
        out.u32(body.size.toLong())
        out.u32(size)
        out.u16(name.size)
        out.u16(0)
        out.write(name)
        out.write(body)
        central.u32(0x02014b50)
        for (value in listOf((3 shl 8) or 20, 20, 0x800, method, 0, 0)) central.u16(value)
        central.u32(crc)
        central.u32(body.size.toLong())
        central.u32(size)
        for (value in listOf(name.size, 0, 0, 0, 0)) central.u16(value)
        central.u32(item.mode.toLong() shl 16)
        central.u32(offset)
        central.write(name)
    }
    val start = out.size().toLong()
    val directory = central.toByteArray()
    out.write(directory)
    out.u32(0x06054b50)
    for (value in listOf(0, 0, items.size, items.size)) out.u16(value)
    out.u32(directory.size.toLong())
    out.u32(start)
    out.u16(0)
    return out.toByteArray()
}

private fun ByteArrayOutputStream.u16(value: Int) {
    write(value and 0xff)
    write(value ushr 8 and 0xff)
}

private fun ByteArrayOutputStream.u32(value: Long) {
    u16((value and 0xffff).toInt())
    u16((value ushr 16 and 0xffff).toInt())
}

private fun deflate(content: ByteArray): ByteArray {
    val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
    deflater.setInput(content)
    deflater.finish()
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(4096)
    while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer))
    deflater.end()
    return out.toByteArray()
}

fun File.writeZip(items: List<ZipItem>): File = apply { writeBytes(zipBytes(items)) }

fun manifest(kind: String, id: String, body: String, name: String = "示例包", extra: String = ""): String = listOf(
    "schema_version = 1",
    "kind = \"$kind\"",
    "id = \"$id\"",
    "name = \"$name\"",
    "version = \"1.0.0\"",
    "license = \"CC0-1.0\"",
    extra,
    body
).joinToString("\n")

fun phraseManifest(id: String = "demo", text: String = "示例路 2 号") =
    manifest("phrase_table", id, "[[phrases]]\nkey = \"dz\"\ntext = \"$text\"\nposition = 2")

fun symbolManifest(id: String = "arrows") =
    manifest("symbol_set", id, "[[groups]]\ntab = \"symbols\"\ntitle = \"箭头\"\nitems = [\"→\", \"←\"]")

fun commandManifest(id: String = "sig", template: String = "{date} 示例名") = manifest(
    "command_table",
    id,
    "[[commands]]\ntrigger = \"sig\"\ntitle = \"签名\"\ntemplate = '$template'"
)

fun wave(extra: Int = 4): ByteArray = "RIFF".toByteArray() + ByteArray(4) + "WAVE".toByteArray() + ByteArray(extra)

fun soundManifest(id: String = "tap", sounds: String = "default = \"key.wav\"") =
    manifest("sound", id, "[sounds]\n$sounds")

fun File.pack(files: Map<String, ByteArray>): File = apply {
    mkdirs()
    for ((name, content) in files) File(this, name).writeBytes(content)
}

fun File.pack(manifest: String, vararg others: Pair<String, ByteArray>): File =
    pack(mapOf("plugin.toml" to manifest.toByteArray()) + others.toMap())

package app.msime.android.upgrade

import java.util.zip.CRC32

private const val SEPARATOR = '\u001E'

private const val SNAPSHOT_FORMAT = 2

internal fun record(vararg fields: Any): String = fields.joinToString("\t") { escaped(it.toString()) }

internal fun snapshotText(records: List<String>): String {
    val lines =
        listOf(record("H", "msime-userdata", SNAPSHOT_FORMAT, "snapshot", 0)) + records + record("E", records.size)
    return lines.joinToString("") { line ->
        val checksum = CRC32().apply { update(line.toByteArray()) }.value
        line + "\t" + checksum.toString(16).padStart(8, '0') + "\n"
    }
}

private fun escaped(field: String): String = buildString {
    for (character in field) {
        when (character) {
            '\\' -> append("\\\\")
            '\t' -> append("\\t")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            SEPARATOR -> append("\\s")
            else -> append(character)
        }
    }
}

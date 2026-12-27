package app.msime.android.packs

import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.file.Files
import java.nio.file.LinkOption

internal const val MANIFEST = "plugin.toml"

private const val MOST_FILES = 16
private const val LONGEST_NAME = 64
private const val LARGEST_NOTE = 64 * 1024
private val NOTES = setOf("txt", "md")
private val DEVICE = Regex("(?i)(con|prn|aux|nul|com[0-9]+|lpt[0-9]+)(\\..*)?")

private fun validFileName(name: String): Boolean = name.length in 1..LONGEST_NAME &&
    name.first().isAsciiAlphanumeric() && name.all { it.isAsciiAlphanumeric() || it in ".-_" } &&
    !DEVICE.matches(name)

private fun Char.isAsciiAlphanumeric(): Boolean = this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9'

internal fun decodeUtf8(bytes: ByteArray): String? = try {
    Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes))
        .toString()
} catch (error: CharacterCodingException) {
    null
}

internal class PackFiles(private val directory: File) {
    private val files: Map<String, File>
    private val claimed = HashSet<String>()

    init {
        val found = directory.listFiles().orEmpty().filterNot { it.name.startsWith(".") }
        if (found.size > MOST_FILES) refuse(PackProblem.PACK_FILES, "${found.size}")
        for (file in found) {
            val regular = Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS)
            if (!regular || !validFileName(file.name)) refuse(PackProblem.PACK_FILES, file.name)
        }
        files = found.associateBy { it.name }
    }

    fun manifest(): File = files[MANIFEST] ?: refuse(PackProblem.NO_MANIFEST)

    fun data(name: String, extension: String, largest: Int): File {
        val file = files[name]
        if (file == null || name == MANIFEST || !name.lowercase().endsWith(".$extension")) {
            refuse(PackProblem.DATA_FILE, name)
        }
        if (file.length() !in 1..largest.toLong()) refuse(PackProblem.DATA_FILE, name)
        claimed += name
        return file
    }

    fun refuseStrays() {
        for ((name, file) in files) {
            if (name == MANIFEST || name in claimed) continue
            val note = name.substringAfterLast('.', "").lowercase() in NOTES && file.length() <= LARGEST_NOTE
            if (!note) refuse(PackProblem.PACK_FILES, name)
        }
    }
}

package app.msime.android.ime

import android.content.Context
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

private const val ASSET = "model/sc.lm"
private const val ASSET_DIGEST = "$ASSET.sha256"
private const val DIRECTORY = "shipped-model"
private const val BUFFER_BYTES = 64 * 1024

class ShippedLanguageModel(
    private val directory: File,
    private val digest: () -> InputStream,
    private val asset: () -> InputStream
) {
    val file = File(directory, "sc.lm")
    private val checked = File(directory, "sc.lm.checked")

    fun install(): Boolean = synchronized(lock) {
        try {
            val expected = digest().use { it.readBytes().decodeToString().trim() }
            removeOthers()
            unchanged(expected) || ((intact(file, expected) || unpack(expected)) && remember(expected))
        } catch (e: IOException) {
            false
        }
    }

    private fun removeOthers() {
        directory.listFiles().orEmpty().filter { it != file && it != checked }.forEach { it.delete() }
    }

    private fun unchanged(expected: String) = file.isFile && checked.isFile && checked.readText() == stamp(expected)

    private fun remember(expected: String): Boolean {
        checked.writeText(stamp(expected))
        return true
    }

    private fun stamp(expected: String) = "$expected ${file.length()} ${file.lastModified()}"

    private fun unpack(expected: String): Boolean {
        directory.mkdirs()
        val partial = File(directory, "${file.name}.part")
        try {
            asset().use { input ->
                partial.outputStream().use { output ->
                    input.copyTo(output, BUFFER_BYTES)
                    output.fd.sync()
                }
            }
            return intact(partial, expected) && partial.renameTo(file)
        } finally {
            partial.delete()
        }
    }

    private fun intact(candidate: File, expected: String): Boolean {
        if (!candidate.isFile) return false
        val digest = MessageDigest.getInstance("SHA-256")
        candidate.inputStream().use { input ->
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) } == expected
    }

    private companion object {
        val lock = Any()
    }
}

fun shippedLanguageModel(context: Context) = ShippedLanguageModel(
    File(context.noBackupFilesDir, DIRECTORY),
    { context.assets.open(ASSET_DIGEST) },
    { context.assets.open(ASSET) }
)

package app.msime.android.handwriting

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipInputStream

private const val RELEASE = "https://github.com/tegaki/tegaki/releases/download/v0.3"
private const val LARGEST_FILE = 128L shl 20
private const val LICENCE_ENTRY = "COPYING"

val publishedModels: Map<HandwritingLanguage, ModelDownload> = linkedMapOf(
    HandwritingLanguage.SIMPLIFIED to ModelDownload(
        "$RELEASE/tegaki-zinnia-simplified-chinese-0.3.zip",
        "45bb61a9a5e1ff571de9ac0711c316f29a064260feea6f5db6979ecd980498a3",
        18_680_168,
        "Tegaki 0.3",
        "LGPL-2.1"
    )
)

internal val HandwritingLanguage.modelName: String?
    get() = when (this) {
        HandwritingLanguage.SIMPLIFIED -> "handwriting-zh_CN"
        HandwritingLanguage.ENGLISH -> null
    }

class ModelStore(
    private val directory: File,
    private val validate: (File) -> Boolean,
    private val catalog: Map<HandwritingLanguage, ModelDownload> = publishedModels,
    private val sizeLimit: Long = LARGEST_FILE
) {
    private val received = ConcurrentHashMap<HandwritingLanguage, Long>()

    fun offer(language: HandwritingLanguage): ModelDownload? = catalog[language]

    fun installed(language: HandwritingLanguage): File? = modelFile(language)?.takeIf { it.isFile }

    fun sizeBytes(language: HandwritingLanguage): Long = installed(language)?.length() ?: 0

    fun licence(language: HandwritingLanguage): String? = licenceFile(language)?.takeIf { it.isFile }?.readText()

    fun progress(language: HandwritingLanguage): Float? {
        val bytes = received[language] ?: return null
        val total = catalog[language]?.bytes ?: return null
        return (bytes.toFloat() / total).coerceIn(0f, 1f)
    }

    fun delete(language: HandwritingLanguage) {
        modelFile(language)?.delete()
        licenceFile(language)?.delete()
    }

    fun download(language: HandwritingLanguage, fetcher: ModelFetcher): Boolean {
        val offer = catalog[language] ?: return false
        if (received.putIfAbsent(language, 0L) != null) return false
        return try {
            withScratch { archive ->
                fetcher.fetch(offer.url, archive) { received[language] = it } &&
                    sha256(archive) == offer.sha256 &&
                    installArchive(language, archive)
            }
        } finally {
            received.remove(language)
        }
    }

    fun import(language: HandwritingLanguage, input: InputStream): Boolean = withScratch { file ->
        copyWithinLimit(input, file) &&
            if (isArchive(file)) installArchive(language, file) else install(language, file, null)
    }

    private fun modelFile(language: HandwritingLanguage) = language.modelName?.let { File(directory, "$it.model") }

    private fun licenceFile(language: HandwritingLanguage) =
        language.modelName?.let { File(directory, "$it.$LICENCE_ENTRY") }

    private fun withScratch(use: (File) -> Boolean): Boolean {
        var scratch: File? = null
        return try {
            directory.mkdirs()
            val file = File.createTempFile("incoming", ".part", directory)
            scratch = file
            use(file)
        } catch (e: IOException) {
            false
        } finally {
            scratch?.delete()
        }
    }

    private fun installArchive(language: HandwritingLanguage, archive: File): Boolean = withScratch { model ->
        var found = false
        var licence: ByteArray? = null
        var oversized = false
        ZipInputStream(archive.inputStream()).use { zip ->
            while (!oversized) {
                val entry = zip.nextEntry ?: break
                val name = entry.name.substringAfterLast('/')
                if (!found && name.endsWith(".model")) {
                    found = true
                    oversized = !copyWithinLimit(zip, model)
                } else if (name == LICENCE_ENTRY) {
                    withScratch { text ->
                        if (copyWithinLimit(zip, text)) licence = text.readBytes()
                        true
                    }
                }
            }
        }
        found && !oversized && install(language, model, licence)
    }

    private fun install(language: HandwritingLanguage, model: File, licence: ByteArray?): Boolean {
        val target = modelFile(language) ?: return false
        val terms = licenceFile(language) ?: return false
        if (!validate(model)) return false
        Files.move(model.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        if (licence == null) terms.delete() else terms.writeBytes(licence)
        return true
    }

    private fun copyWithinLimit(input: InputStream, target: File): Boolean {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        target.outputStream().use { output ->
            while (true) {
                val count = input.read(buffer)
                if (count == -1) return true
                total += count
                if (total > sizeLimit) return false
                output.write(buffer, 0, count)
            }
        }
    }

    private fun isArchive(file: File): Boolean = file.inputStream().use {
        it.read() == 'P'.code && it.read() == 'K'.code
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        file.inputStream().use { input ->
            while (true) {
                val count = input.read(buffer)
                if (count == -1) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

package app.msime.android.data.backup

import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class BackupFile(val path: String, val source: File)

class BackupLimits(
    val maxEntries: Int = 20_000,
    val maxContent: Long = 512L shl 20,
    val maxTotal: Long = 4L shl 30,
    val maxPacks: Long = 1L shl 30
)

enum class ArchiveProblem {
    NOT_ARCHIVE,
    NO_MANIFEST,
    UNKNOWN_FORMAT,
    NEWER_VERSION,
    MISMATCH,
    BAD_PATH,
    TOO_MANY,
    TOO_LARGE,
    BAD_SETTINGS,
    NO_SPACE
}

sealed interface Extraction {
    class Accepted(val hasSettings: Boolean) : Extraction

    class Rejected(val problem: ArchiveProblem) : Extraction
}

private class Refusal(val problem: ArchiveProblem) : Exception()

class BackupArchive(val limits: BackupLimits = BackupLimits()) {
    fun write(files: List<BackupFile>, target: File): Boolean {
        val pending = File(target.absoluteFile.parentFile, target.name + ".part")
        return try {
            val items = files.map { measure(it) }
            pending.outputStream().use { file ->
                ZipOutputStream(file).use { zip ->
                    zip.putNextEntry(ZipEntry(BackupPaths.MANIFEST))
                    zip.write(BackupManifest.encode(items).toByteArray())
                    zip.closeEntry()
                    for (entry in files) {
                        zip.putNextEntry(ZipEntry(entry.path))
                        entry.source.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
            }
            val verified = verify(pending)
            if (verified) Files.move(pending.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            verified
        } catch (e: IOException) {
            false
        } finally {
            pending.delete()
        }
    }

    fun extract(archive: File, into: File, dictionaryOnly: Boolean = false): Extraction = guarded {
        read(archive, dictionaryOnly) { path, hasSettings ->
            if (hasSettings || BackupPaths.isDictionary(path)) File(into, path) else null
        }.also { hasSettings ->
            if (hasSettings) checkSettings(File(into, BackupPaths.SETTINGS))
        }
    }

    private fun verify(archive: File): Boolean = try {
        read(archive, false) { _, _ -> null }
        true
    } catch (e: Refusal) {
        false
    }

    private fun guarded(action: () -> Boolean): Extraction = try {
        Extraction.Accepted(action())
    } catch (e: Refusal) {
        Extraction.Rejected(e.problem)
    } catch (e: ZipException) {
        Extraction.Rejected(ArchiveProblem.NOT_ARCHIVE)
    } catch (e: IOException) {
        Extraction.Rejected(ArchiveProblem.NO_SPACE)
    }

    private fun checkSettings(file: File) {
        if (!app.msime.android.settings.SettingsTransfer.isValid(file.readText())) {
            throw Refusal(ArchiveProblem.BAD_SETTINGS)
        }
    }

    private fun measure(file: BackupFile): ManifestItem {
        val checksum = CRC32()
        var size = 0L
        file.source.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val count = input.read(buffer)
                if (count == -1) break
                checksum.update(buffer, 0, count)
                size += count
            }
        }
        return ManifestItem(file.path, size, checksum.value)
    }

    private fun read(archive: File, dictionaryOnly: Boolean, destination: (String, Boolean) -> File?): Boolean =
        ZipFile(archive).use { zip ->
            val entries = mutableListOf<ZipEntry>()
            val source = zip.entries()
            while (source.hasMoreElements()) {
                entries.add(source.nextElement())
                if (entries.size > limits.maxEntries + 1) throw Refusal(ArchiveProblem.TOO_MANY)
            }
            val items = manifest(zip)
            val files = entries.filter { !it.isDirectory && it.name != BackupPaths.MANIFEST }
            checkNames(entries.map { it.name }, items)
            val hasSettings = !dictionaryOnly && files.any { it.name == BackupPaths.SETTINGS }
            checkCorrespondence(files.map { it.name }, items, hasSettings)
            checkSizes(items)
            val byName = files.associateBy { it.name }
            for (item in items) {
                val entry = byName.getValue(item.path)
                copyVerified(zip, entry, item, destination(item.path, hasSettings))
            }
            hasSettings
        }

    private fun manifest(zip: ZipFile): List<ManifestItem> {
        val entry = zip.getEntry(BackupPaths.MANIFEST) ?: throw Refusal(ArchiveProblem.NO_MANIFEST)
        val bytes = zip.getInputStream(entry).use { input ->
            val buffer = ByteArray(MANIFEST_LIMIT + 1)
            var size = 0
            while (size < buffer.size) {
                val count = input.read(buffer, size, buffer.size - size)
                if (count == -1) break
                size += count
            }
            if (size > MANIFEST_LIMIT) throw Refusal(ArchiveProblem.TOO_LARGE)
            buffer.copyOf(size)
        }
        return when (val parsed = BackupManifest.parse(bytes.decodeToString())) {
            is ParsedManifest.Items -> parsed.items
            is ParsedManifest.Refused -> throw Refusal(parsed.problem)
        }
    }

    private fun checkNames(names: List<String>, items: List<ManifestItem>) {
        val paths = names + items.map { it.path }
        if (paths.any { !BackupPaths.isSafe(it) }) throw Refusal(ArchiveProblem.BAD_PATH)
        for (list in listOf(names, items.map { it.path })) {
            if (list.map { it.lowercase(Locale.ROOT) }.distinct().size != list.size) {
                throw Refusal(ArchiveProblem.BAD_PATH)
            }
        }
    }

    private fun checkCorrespondence(files: List<String>, items: List<ManifestItem>, hasSettings: Boolean) {
        if (files.size > limits.maxEntries) throw Refusal(ArchiveProblem.TOO_MANY)
        if (hasSettings && files.any { !BackupPaths.isListed(it) }) throw Refusal(ArchiveProblem.BAD_PATH)
        if (files.toSet() != items.map { it.path }.toSet()) throw Refusal(ArchiveProblem.MISMATCH)
    }

    private fun checkSizes(items: List<ManifestItem>) {
        var total = 0L
        var content = 0L
        var packs = 0L
        for (item in items) {
            if (item.size < 0 || item.size > limits.maxTotal) throw Refusal(ArchiveProblem.TOO_LARGE)
            total += item.size
            when {
                BackupPaths.isPack(item.path) -> packs += item.size
                !BackupPaths.isModel(item.path) -> content += item.size
            }
            val over = total > limits.maxTotal || content > limits.maxContent || packs > limits.maxPacks
            if (over) throw Refusal(ArchiveProblem.TOO_LARGE)
        }
    }

    private fun copyVerified(zip: ZipFile, entry: ZipEntry, item: ManifestItem, target: File?) {
        target?.parentFile?.mkdirs()
        val checksum = CRC32()
        var size = 0L
        (target?.outputStream() ?: DISCARD).use { output ->
            zip.getInputStream(entry).use { input ->
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count == -1) break
                    size += count
                    if (size > item.size) throw Refusal(ArchiveProblem.MISMATCH)
                    checksum.update(buffer, 0, count)
                    output.write(buffer, 0, count)
                }
            }
        }
        if (size != item.size || checksum.value != item.crc32) throw Refusal(ArchiveProblem.MISMATCH)
    }

    private companion object {
        const val MANIFEST_LIMIT = 8 shl 20

        val DISCARD = object : OutputStream() {
            override fun write(value: Int) = Unit

            override fun write(bytes: ByteArray, offset: Int, length: Int) = Unit
        }
    }
}

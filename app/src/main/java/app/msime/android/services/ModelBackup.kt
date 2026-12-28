package app.msime.android.services

import app.msime.android.data.backup.ModelCounts
import app.msime.android.data.backup.ModelsPort
import app.msime.android.resources.Held
import app.msime.android.resources.InstallResult
import app.msime.android.resources.OptionalResources
import app.msime.android.resources.ResourceState
import app.msime.android.resources.Unpack
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

enum class ModelInstall(val counts: ModelCounts) {
    DONE(ModelCounts()),
    FAILED(ModelCounts(failed = 1)),
    NO_SPACE(ModelCounts(noSpace = 1)),
    BUSY(ModelCounts(busy = 1))
}

class ModelBackup(private val resources: OptionalResources) : ModelsPort {
    fun installedBytes(): Long = resources.catalog.sumOf { resources.sizeBytes(it.id) }

    val ids: List<String> get() = resources.catalog.map { it.id }

    fun knows(id: String): Boolean = resources.catalog.any { it.id == id }

    fun present(id: String): Boolean = held(id) is Held.Usable

    fun held(id: String): Held = resources.held(id)

    fun busy(id: String): Boolean = resources.state(id).let {
        it is ResourceState.Downloading || it is ResourceState.Unpacking
    }

    fun unpackedLimit(id: String): Long = resources.unpackedLimit(id)

    fun installCopies(id: String): Int = resources.installCopies(id)

    fun pack(model: Held.Usable, target: File) {
        val written = mutableMapOf<String, String>()
        target.outputStream().use { file ->
            ZipOutputStream(file).use { zip ->
                for (source in model.files) {
                    zip.putNextEntry(ZipEntry(source.name))
                    val digest = MessageDigest.getInstance("SHA-256")
                    DigestInputStream(source.inputStream(), digest).use { it.copyTo(zip) }
                    written[source.name] = digest.digest().joinToString("") { "%02x".format(it) }
                    zip.closeEntry()
                }
            }
        }
        if (resources.contentId(written) != model.content) throw IOException("changed while packing")
    }

    fun unpackedBytes(id: String, archive: File): Long = ZipFile(archive).use { zip ->
        resources.fileNames(id).sumOf { zip.getEntry(it)?.size ?: 0L }
    }

    fun unpack(id: String, archive: File, into: File): String {
        val written = mutableMapOf<String, String>()
        var room = resources.unpackedLimit(id)
        ZipFile(archive).use { zip ->
            for (name in resources.fileNames(id)) {
                val entry = zip.getEntry(name) ?: continue
                val digest = MessageDigest.getInstance("SHA-256")
                DigestInputStream(zip.getInputStream(entry), digest).use { input ->
                    File(into, name).outputStream().use { output ->
                        val buffer = ByteArray(BUFFER)
                        while (true) {
                            val count = input.read(buffer)
                            if (count == -1) break
                            room -= count
                            if (room < 0) throw ZipException("too large")
                            output.write(buffer, 0, count)
                        }
                    }
                }
                written[name] = digest.digest().joinToString("") { "%02x".format(it) }
            }
        }
        return resources.contentId(written)
    }

    fun install(id: String, source: File, downloadable: Boolean = false): ModelInstall = try {
        when (resources.installUnpacked(id, source, downloadable)) {
            InstallResult.INSTALLED -> ModelInstall.DONE
            InstallResult.BUSY -> ModelInstall.BUSY
            InstallResult.STORAGE, InstallResult.NO_SPACE -> ModelInstall.NO_SPACE
            else -> ModelInstall.FAILED
        }
    } catch (e: IOException) {
        ModelInstall.NO_SPACE
    }

    override fun restore(directory: File): ModelCounts {
        val (known, unknown) = directory.listFiles().orEmpty().sortedBy { it.isFile }
            .map { it to resourceFor(it) }
            .partition { it.second != null }
        return known.fold(ModelCounts(unknown = unknown.size)) { counts, (entry, id) ->
            counts + restoreOne(checkNotNull(id), entry, directory).counts
        }
    }

    private fun restoreOne(id: String, entry: File, directory: File): ModelInstall {
        if (present(id)) return ModelInstall.DONE
        if (busy(id)) return ModelInstall.BUSY
        var source = entry
        return try {
            source = unpacked(entry, directory)
            install(id, source)
        } catch (e: IOException) {
            ModelInstall.NO_SPACE
        } finally {
            source.deleteRecursively()
        }
    }

    private fun resourceFor(entry: File): String? {
        if (entry.isDirectory) return resources.catalog.firstOrNull { it.id == entry.name }?.id
        val named = resources.catalog.filter { (it.unpack as? Unpack.Single)?.fileName == entry.name }
        return named.singleOrNull()?.id
    }

    private fun unpacked(entry: File, directory: File): File {
        if (entry.isDirectory) return entry
        val holder = Files.createTempDirectory(directory.toPath(), LOOSE).toFile()
        Files.move(entry.toPath(), File(holder, entry.name).toPath())
        return holder
    }

    private companion object {
        const val LOOSE = "loose"
        const val BUFFER = 64 * 1024
    }
}

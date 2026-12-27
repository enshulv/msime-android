package app.msime.android.services.sync

import app.msime.android.data.backup.BackupScratch
import app.msime.android.data.backup.ModelCounts
import app.msime.android.services.ModelBackup
import app.msime.android.services.ModelInstall
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.zip.ZipException

private class RemoteModel(val id: String, val content: String, val bytes: Long) {
    val name = "$id.$content.$bytes.zip"

    companion object {
        private val PATTERN = Regex("(.+)\\.([0-9a-f]{64})\\.([0-9]+)\\.zip")

        fun parse(name: String): RemoteModel? {
            val (id, content, bytes) = PATTERN.matchEntire(name)?.destructured ?: return null
            return RemoteModel(id, content, bytes.toLongOrNull() ?: return null)
        }
    }
}

private class Stored(val model: RemoteModel, val size: Long) {
    val whole get() = size == model.bytes
}

private const val ARCHIVE_OVERHEAD = 1L shl 20

internal class ModelSync(
    private val store: RemoteStore,
    private val models: ModelBackup,
    private val scratch: File,
    private val cancelled: () -> Boolean,
    private val usableSpace: (File) -> Long = File::getUsableSpace
) {
    fun upload(device: String, allowed: () -> Boolean): Int {
        if (!allowed()) return 0
        val installed = models.installed()
        val directory = directory(device)
        val listing = store.list(directory) as? Remote.Ok ?: return installed.size
        val stored = listing.value.mapNotNull { entry -> RemoteModel.parse(entry.name)?.let { Stored(it, entry.size) } }
        var failed = 0
        for (id in installed) {
            if (cancelled() || !allowed()) return failed
            val current = try {
                send(id, directory, stored)
            } catch (e: IOException) {
                null
            }
            if (current == null) {
                failed++
            } else {
                stored.filter { it.model.id == id && it.model.name != current }.forEach { drop(directory, it) }
            }
        }
        stored.filter { it.model.id !in installed }.forEach { drop(directory, it) }
        return failed
    }

    fun restore(device: String, proceed: (bytes: Long) -> Boolean = { true }): ModelCounts {
        val directory = directory(device)
        val listing = store.list(directory) as? Remote.Ok ?: return ModelCounts(unlisted = true)
        val (known, unknown) = listing.value
            .map { entry -> entry to RemoteModel.parse(entry.name)?.takeIf { models.knows(it.id) } }
            .partition { it.second != null }
        val versions = known.map { (entry, model) -> Stored(checkNotNull(model), entry.size) }.groupBy { it.model.id }
        val wanted = versions.filterKeys { !models.present(it) && !models.busy(it) }
            .values.sumOf { copies -> copies.filter(::usable).maxOfOrNull { it.model.bytes } ?: 0L }
        if (wanted > 0 && !proceed(wanted)) return ModelCounts()
        return versions.entries.fold(ModelCounts(unknown = unknown.size)) { counts, (id, stored) ->
            counts + restoreOne(id, directory, stored).counts
        }
    }

    private fun send(id: String, directory: String, stored: List<Stored>): String? {
        val content = models.fingerprint(id) ?: return null
        stored.firstOrNull { it.model.id == id && it.model.content == content && it.whole }
            ?.let { return it.model.name }
        return scratch.withTemporaryFile { archive ->
            models.pack(id, archive)
            val name = RemoteModel(id, content, archive.length()).name
            name.takeIf { store.upload("$directory/$name", archive) is Remote.Ok }
        }
    }

    private fun drop(directory: String, stored: Stored) {
        store.delete("$directory/${stored.model.name}")
    }

    private fun restoreOne(id: String, directory: String, versions: List<Stored>): ModelInstall {
        if (models.present(id)) return ModelInstall.DONE
        if (models.busy(id)) return ModelInstall.BUSY
        var result = ModelInstall.FAILED
        for (stored in versions) {
            if (cancelled()) return ModelInstall.FAILED
            result = fetch(directory, stored)
            if (result == ModelInstall.DONE || result == ModelInstall.BUSY) break
        }
        return result
    }

    private fun fetch(directory: String, stored: Stored): ModelInstall {
        val id = stored.model.id
        val bytes = stored.model.bytes
        if (!usable(stored)) return ModelInstall.FAILED
        if (!room(bytes)) return ModelInstall.NO_SPACE
        return try {
            scratch.withTemporaryFile { archive ->
                when {
                    store.download("$directory/${stored.model.name}", archive) !is Remote.Ok ->
                        if (room(bytes)) ModelInstall.FAILED else ModelInstall.NO_SPACE

                    archive.length() != bytes -> ModelInstall.FAILED

                    else -> install(id, archive)
                }
            }
        } catch (e: ZipException) {
            ModelInstall.FAILED
        } catch (e: IOException) {
            ModelInstall.NO_SPACE
        }
    }

    private fun usable(stored: Stored): Boolean {
        val half = stored.size != 0L && !stored.whole
        return !half && stored.model.bytes <= models.unpackedLimit(stored.model.id) + ARCHIVE_OVERHEAD
    }

    private fun install(id: String, archive: File): ModelInstall {
        val unpacked = models.unpackedBytes(id, archive)
        if (unpacked > models.unpackedLimit(id)) return ModelInstall.FAILED
        if (!room(unpacked * models.installCopies(id))) return ModelInstall.NO_SPACE
        val holder = Files.createTempDirectory(scratch.toPath(), BackupScratch.SYNC_PREFIX).toFile()
        return try {
            models.unpack(id, archive, holder)
            archive.delete()
            models.install(id, holder)
        } finally {
            holder.deleteRecursively()
        }
    }

    private fun room(bytes: Long): Boolean {
        scratch.mkdirs()
        return usableSpace(scratch) >= bytes
    }

    private fun directory(device: String) = "${DeviceCatalog.DEVICES}/$device/models"
}

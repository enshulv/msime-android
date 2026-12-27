package app.msime.android.services.sync

import app.msime.android.data.backup.BackupScratch
import app.msime.android.data.backup.ModelCounts
import app.msime.android.resources.Held
import app.msime.android.resources.Origin
import app.msime.android.services.ModelBackup
import app.msime.android.services.ModelInstall
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.zip.ZipException

private const val OFFICIAL = "official"
private const val OWN = "own"

private class RemoteModel(val id: String, val official: Boolean, val content: String, val bytes: Long) {
    val name = "$id.${if (official) OFFICIAL else OWN}.$content.$bytes.zip"

    companion object {
        private val PATTERN = Regex("(.+)\\.($OFFICIAL|$OWN)\\.([0-9a-f]{64})\\.([0-9]+)\\.zip")

        fun parse(name: String): RemoteModel? {
            val (id, source, content, bytes) = PATTERN.matchEntire(name)?.destructured ?: return null
            return RemoteModel(id, source == OFFICIAL, content, bytes.toLongOrNull() ?: return null)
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
        val directory = directory(device)
        val listing = store.list(directory) as? Remote.Ok ?: return models.ids.count { installed(models.held(it)) }
        val stored = listing.value.mapNotNull { entry -> RemoteModel.parse(entry.name)?.let { Stored(it, entry.size) } }
        var failed = 0
        for (id in models.ids) {
            if (cancelled() || !allowed()) return failed
            val mine = stored.filter { it.model.id == id }
            when (val held = models.held(id)) {
                is Held.Usable -> {
                    val current = send(held, id, directory, mine, allowed)
                    if (current != null) {
                        superseded(held, mine, current).forEach { drop(directory, it) }
                    } else if (allowed()) {
                        failed++
                    }
                }

                is Held.Deleted -> if (held.downloadable) {
                    mine.filter {
                        it.model.official
                    }.forEach { drop(directory, it) }
                }

                Held.Broken -> failed++

                Held.Absent -> if (mine.isNotEmpty()) failed++
            }
        }
        return failed
    }

    private fun superseded(held: Held.Usable, mine: List<Stored>, current: String): List<Stored> {
        if (held.origin == Origin.RESTORED) return emptyList()
        val official = held.origin == Origin.DOWNLOADABLE
        return mine.filter { it.model.official == official && it.model.name != current }
    }

    private fun installed(held: Held) = held is Held.Usable || held is Held.Broken

    fun restore(device: String, proceed: (bytes: Long) -> Boolean = { true }): ModelCounts {
        val directory = directory(device)
        val listing = store.list(directory) as? Remote.Ok ?: return ModelCounts(unlisted = true)
        val (known, unknown) = listing.value
            .map { entry -> entry to RemoteModel.parse(entry.name)?.takeIf { models.knows(it.id) } }
            .partition { it.second != null }
        val versions = known.map { (entry, model) -> Stored(checkNotNull(model), entry.size) }
            .sortedBy { it.model.official }
            .groupBy { it.model.id }
        val missing = versions.filterKeys { !models.present(it) }
        val wanted = missing.filterKeys { !models.busy(it) }
            .values.sumOf { copies -> copies.filter(::usable).maxOfOrNull { it.model.bytes } ?: 0L }
        if (wanted > 0 && !proceed(wanted)) return ModelCounts()
        return missing.entries.fold(ModelCounts(unknown = unknown.size)) { counts, (id, stored) ->
            counts + restoreOne(id, directory, stored).counts
        }
    }

    private fun send(
        held: Held.Usable,
        id: String,
        directory: String,
        mine: List<Stored>,
        allowed: () -> Boolean
    ): String? {
        val official = held.origin == Origin.DOWNLOADABLE
        mine.firstOrNull { it.model.official == official && it.model.content == held.content && it.whole }
            ?.let { return it.model.name }
        return try {
            scratch.withTemporaryFile { archive ->
                models.pack(held, archive)
                val name = RemoteModel(id, official, held.content, archive.length()).name
                name.takeIf { store.upload("$directory/$name", archive, allowed) is Remote.Ok }
            }
        } catch (e: IOException) {
            null
        }
    }

    private fun drop(directory: String, stored: Stored) {
        store.delete("$directory/${stored.model.name}")
    }

    private fun restoreOne(id: String, directory: String, versions: List<Stored>): ModelInstall {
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

                    else -> install(stored.model, archive)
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

    private fun install(model: RemoteModel, archive: File): ModelInstall {
        val id = model.id
        val unpacked = models.unpackedBytes(id, archive)
        if (unpacked > models.unpackedLimit(id)) return ModelInstall.FAILED
        if (!room(unpacked * models.installCopies(id))) return ModelInstall.NO_SPACE
        val holder = Files.createTempDirectory(scratch.toPath(), BackupScratch.SYNC_PREFIX).toFile()
        return try {
            if (models.unpack(id, archive, holder) != model.content) return ModelInstall.FAILED
            archive.delete()
            models.install(id, holder, model.official)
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

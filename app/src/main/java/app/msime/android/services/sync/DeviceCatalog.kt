package app.msime.android.services.sync

import app.msime.android.data.backup.BackupScratch
import app.msime.android.settings.boundedJson
import java.io.File
import org.json.JSONException
import org.json.JSONObject

data class SyncDevice(
    val id: String,
    val name: String,
    val revision: String,
    val uploadedSeconds: Long,
    val size: Long,
    val isSelf: Boolean
)

internal class Snapshot(val revision: Revision, val name: String)

internal class DeviceCatalog(private val store: ReadableStore, private val selfId: String, private val scratch: File) {
    fun list(): Remote<List<SyncDevice>> {
        val listing = store.list(DEVICES)
        if (listing !is Remote.Ok) return listing as Remote.Failed
        val devices = listing.value.mapNotNull { entry ->
            val id = entry.name.removeSuffix(".json")
            if (entry.name.endsWith(".json") && DEVICE_ID.matches(id)) read(id) else null
        }
        return Remote.Ok(devices.sortedByDescending { it.uploadedSeconds })
    }

    fun fetch(device: SyncDevice, target: File): Remote<Unit> {
        val direct = store.download(snapshotPath(device.id, device.revision), target)
        if (direct !is Remote.Failed || direct.status != NOT_FOUND) return direct
        val newest = snapshots(device.id)?.maxByOrNull { it.revision } ?: return direct
        return store.download("$DEVICES/${device.id}/${newest.name}", target)
    }

    fun snapshots(id: String): List<Snapshot>? {
        val listing = store.list("$DEVICES/$id") as? Remote.Ok ?: return null
        return listing.value.mapNotNull { entry ->
            val revision = if (entry.name.endsWith(".zip")) Revision.parse(entry.name.removeSuffix(".zip")) else null
            revision?.let { Snapshot(it, entry.name) }
        }
    }

    private fun read(id: String): SyncDevice? = scratch.withTemporaryFile { file ->
        if (store.download("$DEVICES/$id.json", file) is Remote.Failed) return@withTemporaryFile null
        try {
            val record = JSONObject(boundedJson(file.readText()))
            val revision = record.getString("revision")
            if (record.getString("device_id") != id || Revision.parse(revision) == null) {
                null
            } else {
                SyncDevice(
                    id,
                    record.getString("hostname"),
                    revision,
                    record.getLong("uploaded_unix"),
                    record.getLong("size"),
                    id == selfId
                )
            }
        } catch (e: JSONException) {
            null
        }
    }

    companion object {
        const val DEVICES = "devices"
        private const val NOT_FOUND = 404

        fun snapshotPath(id: String, revision: String) = "$DEVICES/$id/$revision.zip"
    }
}

internal fun <T> File.withTemporaryFile(action: (File) -> T): T {
    mkdirs()
    val file = File.createTempFile(BackupScratch.SYNC_PREFIX, BackupScratch.SYNC_SUFFIX, this)
    return try {
        action(file)
    } finally {
        file.delete()
    }
}

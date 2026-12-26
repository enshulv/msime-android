package app.msime.android.services.sync

import java.io.File
import org.json.JSONObject

sealed interface UploadResult {
    object Done : UploadResult

    class ListStale(val failure: Remote.Failed) : UploadResult

    class Failed(val failure: Remote.Failed) : UploadResult
}

internal class DeviceDirectory(
    private val store: RemoteStore,
    private val selfId: String,
    private val scratch: File,
    private val clock: () -> Long,
    private val random: () -> Long
) {
    private val catalog = DeviceCatalog(store, selfId, scratch)

    fun list(): Remote<List<SyncDevice>> = catalog.list()

    fun fetch(device: SyncDevice, target: File): Remote<Unit> = catalog.fetch(device, target)

    fun upload(archive: File, deviceName: String, keep: Int): UploadResult {
        val seconds = clock() / 1000
        val revision = Revision.of(seconds, random()).toString()
        val snapshot = store.upload(DeviceCatalog.snapshotPath(selfId, revision), archive)
        if (snapshot is Remote.Failed) return UploadResult.Failed(snapshot)
        val record = JSONObject()
            .put("device_id", selfId)
            .put("hostname", deviceName)
            .put("revision", revision)
            .put("uploaded_unix", seconds)
            .put("size", archive.length())
        val recorded = scratch.withTemporaryFile { file ->
            file.writeText(record.toString())
            store.upload("${DeviceCatalog.DEVICES}/$selfId.json", file)
        }
        if (recorded is Remote.Failed) return UploadResult.ListStale(recorded)
        prune("$revision.zip", keep)
        return UploadResult.Done
    }

    private fun prune(uploaded: String, keep: Int) {
        val others = catalog.snapshots(selfId).orEmpty().filter { it.name != uploaded }
        for (old in others.sortedByDescending { it.revision }.drop(maxOf(keep, 1) - 1)) {
            store.delete("${DeviceCatalog.DEVICES}/$selfId/${old.name}")
        }
    }
}

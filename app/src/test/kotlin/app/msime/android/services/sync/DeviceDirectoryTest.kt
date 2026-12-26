package app.msime.android.services.sync

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val SELF = "0123456789abcdef0123456789abcdef"
private const val OTHER = "ffffffffffffffffffffffffffffffff"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeviceDirectoryTest {
    private val remote = MemoryStore()
    private var now = 1_000_000L
    private var counter = 0L
    private val scratch = scratch()
    private val directory = DeviceDirectory(remote.store, SELF, scratch, { now }, { counter++ })
    private val archive = scratch().write("a.zip", "archive")

    private fun upload(keep: Int = 5) = directory.upload(archive, "Pixel", keep)

    private fun snapshots(device: String = SELF) = remote.files.keys
        .filter { it.startsWith("devices/$device/") }
        .map { it.substringAfterLast('/') }

    private fun record(device: String, revision: String, uploaded: Long, id: String = device) {
        remote.files["devices/$device.json"] = JSONObject()
            .put("device_id", id).put("hostname", "h-$device").put("revision", revision)
            .put("uploaded_unix", uploaded).put("size", 7).toString().toByteArray()
    }

    @Test
    fun uploadingWritesTheSnapshotThenTheDeviceRecord() {
        assertEquals(UploadResult.Done, upload())
        assertEquals(listOf("put devices/$SELF/1000-0.zip", "put devices/$SELF.json"), remote.calls.take(2))
        val record = JSONObject(String(remote.files.getValue("devices/$SELF.json")))
        assertEquals(SELF, record.getString("device_id"))
        assertEquals("Pixel", record.getString("hostname"))
        assertEquals("1000-0", record.getString("revision"))
        assertEquals(1000L, record.getLong("uploaded_unix"))
        assertEquals(7L, record.getLong("size"))
    }

    @Test
    fun onlyTheNewestSnapshotsAreKept() {
        repeat(4) {
            upload(keep = 3)
            now += 1000
        }
        assertEquals(listOf("1001-1.zip", "1002-2.zip", "1003-3.zip"), snapshots())
    }

    @Test
    fun revisionsAreOrderedNumericallyNotAsText() {
        for (name in listOf("9-1", "10-1", "100-2", "100-10")) remote.files["devices/$SELF/$name.zip"] = byteArrayOf()
        upload(keep = 3)
        assertEquals(setOf("100-10.zip", "100-2.zip", "1000-0.zip"), snapshots().toSet())
    }

    @Test
    fun theJustUploadedSnapshotSurvivesAClockThatRunsBehind() {
        for (name in listOf("5000-1", "6000-1")) remote.files["devices/$SELF/$name.zip"] = byteArrayOf()
        upload(keep = 1)
        assertEquals(listOf("1000-0.zip"), snapshots())
    }

    @Test
    fun otherDevicesAndUnrecognisedFilesAreNeverDeleted() {
        remote.files["devices/$OTHER/1-1.zip"] = byteArrayOf()
        remote.files["devices/$SELF/notes.txt"] = byteArrayOf()
        remote.files["devices/$SELF/x-1.zip"] = byteArrayOf()
        upload(keep = 1)
        assertEquals(listOf("1-1.zip"), snapshots(OTHER))
        assertTrue(snapshots().containsAll(listOf("notes.txt", "x-1.zip")))
    }

    @Test
    fun aFailedSnapshotUploadChangesNothingElse() {
        remote.failing.add("put devices/$SELF/1000-0.zip")
        val result = upload(keep = 1) as UploadResult.Failed
        assertEquals(507, result.failure.status)
        assertEquals(listOf("put devices/$SELF/1000-0.zip"), remote.calls)
    }

    @Test
    fun aFailedRecordUpdateStillCountsAsUploadedAndSkipsCleanup() {
        remote.files["devices/$SELF/1-1.zip"] = byteArrayOf()
        remote.failing.add("put-suffix")
        assertTrue(upload(keep = 1) is UploadResult.ListStale)
        assertEquals(listOf("1-1.zip", "1000-0.zip"), snapshots())
    }

    @Test
    fun devicesAreListedNewestFirstWithSelfMarkedAndBrokenRecordsSkipped() {
        record(SELF, "1-1", 10)
        record(OTHER, "2-2", 20)
        record("a".repeat(32), "3-../x", 30)
        record("b".repeat(32), "4-4", 40, id = "../evil")
        remote.files["devices/${"c".repeat(32)}.json"] = "nonsense".toByteArray()
        remote.files["devices/${"d".repeat(32)}.json"] = "{}".toByteArray()
        remote.files["devices/notes.json"] = "{}".toByteArray()
        remote.failing.add("get devices/${"e".repeat(32)}.json")
        record("e".repeat(32), "5-5", 50)
        val devices = (directory.list() as Remote.Ok).value
        assertEquals(listOf(OTHER, SELF), devices.map { it.id })
        assertEquals(listOf(false, true), devices.map { it.isSelf })
        assertEquals("h-$OTHER", devices.first().name)
    }

    @Test
    fun noDevicesIsAnEmptyList() {
        assertEquals(emptyList<SyncDevice>(), (directory.list() as Remote.Ok).value)
    }

    private fun device(id: String, revision: String) = SyncDevice(id, "h", revision, 0, 0, false)

    @Test
    fun fetchDownloadsTheSnapshotTheRecordPointsTo() {
        remote.files["devices/$OTHER/2-2.zip"] = "two".toByteArray()
        remote.files["devices/$OTHER/3-3.zip"] = "three".toByteArray()
        val target = File(scratch, "t")
        assertTrue(directory.fetch(device(OTHER, "2-2"), target) is Remote.Ok)
        assertEquals("two", target.readText())
    }

    @Test
    fun aMissingSnapshotFallsBackToTheNewestInTheDeviceDirectory() {
        remote.files["devices/$OTHER/9-9.zip"] = "nine".toByteArray()
        remote.files["devices/$OTHER/10-1.zip"] = "ten".toByteArray()
        val target = File(scratch, "t")
        assertTrue(directory.fetch(device(OTHER, "1-1"), target) is Remote.Ok)
        assertEquals("ten", target.readText())
    }

    @Test
    fun aDeviceWithNothingLeftReportsTheMissingFile() {
        val result = directory.fetch(device(OTHER, "1-1"), File(scratch, "t")) as Remote.Failed
        assertEquals(404, result.status)
    }

    @Test
    fun twoUploadsInTheSameSecondKeepBothSnapshots() {
        upload()
        upload()
        assertEquals(2, snapshots().size)
        assertNotEquals(snapshots()[0], snapshots()[1])
    }

    @Test
    fun theDeviceIdentifierIsThirtyTwoHexDigitsAndStaysPut() {
        val file = File(scratch(), "nested/device_id")
        val first = DeviceIdentity(file).id()
        assertTrue(Regex("[0-9a-f]{32}").matches(first))
        assertEquals(first, DeviceIdentity(file).id())
        file.writeText("garbage")
        assertNotEquals("garbage", DeviceIdentity(file).id())
    }
}

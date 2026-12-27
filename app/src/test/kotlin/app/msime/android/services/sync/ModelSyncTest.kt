package app.msime.android.services.sync

import app.msime.android.data.backup.ModelCounts
import app.msime.android.net.FakeServer
import app.msime.android.net.save
import app.msime.android.resources.OptionalResources
import app.msime.android.resources.ResourceState
import app.msime.android.services.ModelBackup
import app.msime.android.services.Models
import app.msime.android.services.place
import app.msime.android.services.text
import java.io.File
import java.net.URLDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val MODEL = "language-model"
private const val OTHER = "english-phrases"
private const val SPEECH = "speech"
private const val HANDWRITING = "handwriting"
private const val SELF = "a1b2c3d4e5f60718293a4b5c6d7e8f90"
private const val DIRECTORY = "devices/$SELF/models"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ModelSyncTest {
    private val models = Models()
    private val remote = MemoryStore()

    private fun sync(
        resources: OptionalResources,
        store: RemoteStore = remote.store,
        space: Long = Long.MAX_VALUE,
        scratchDirectory: File = scratch()
    ) = ModelSync(store, ModelBackup(resources), scratchDirectory, { false }) { space }

    private fun upload(resources: OptionalResources) = sync(resources).upload(SELF) { true }

    private fun held() = remote.files.keys.filter { it.startsWith("$DIRECTORY/") }.toSet()

    private fun heldFor(id: String) = held().single { it.startsWith("$DIRECTORY/$id.") }

    private fun sent() = remote.calls.filter { it.startsWith("put ") }

    private fun allInstalled(resources: OptionalResources) {
        assertEquals(models.language, resources.text(MODEL, "sc.lm"))
        assertEquals(models.phrases, resources.text(OTHER, "phrases.msd"))
        assertEquals("weights", resources.text(SPEECH, "model.onnx"))
        assertEquals("tokens", resources.text(SPEECH, "tokens.txt"))
        assertEquals("strokes of mine", resources.text(HANDWRITING, "model"))
        assertEquals("licence", resources.text(HANDWRITING, "COPYING"))
    }

    @Test
    fun eachInstalledResourceIsKeptOnceAndNotSentAgain() {
        val phone = models.full()

        assertEquals(0, upload(phone))
        assertEquals(4, held().size)
        assertEquals(0, upload(phone))

        assertEquals(4, sent().size)
    }

    @Test
    fun aNewVersionIsSentAloneAndTheOldOneAndTheUninstalledOnesGo() {
        val phone = models.full()
        upload(phone)
        val before = held()
        val stray = "$DIRECTORY/readme.txt"
        val history = "devices/$SELF/100-1.zip"
        remote.files[stray] = ByteArray(1)
        remote.files[history] = ByteArray(1)
        remote.calls.clear()
        phone.place(HANDWRITING, "model" to "strokes written later")
        phone.delete(SPEECH)

        assertEquals(0, upload(phone))

        assertEquals(1, sent().size)
        assertTrue("${sent()}", sent().single().contains("/$HANDWRITING."))
        assertEquals(3, held().filter { it != stray }.size)
        assertTrue(heldFor(HANDWRITING) !in before)
        assertTrue(held().none { "/$SPEECH." in it })
        assertTrue(stray in remote.files && history in remote.files)
    }

    @Test
    fun aDamagedInstalledModelIsCountedAndItsStoredCopyStays() {
        val phone = models.full()
        upload(phone)
        val stored = heldFor(MODEL)
        phone.ready(MODEL)!!.file("sc.lm").writeText("rotten ".repeat(100))

        assertEquals(1, upload(phone))

        assertEquals(stored, heldFor(MODEL))
    }

    @Test
    fun aFailedUploadIsCountedAndTheOthersAndTheOldVersionStay() {
        val phone = models.full()
        upload(phone)
        val old = heldFor(HANDWRITING)
        phone.place(HANDWRITING, "model" to "strokes written later")
        phone.delete(OTHER)
        val failing = object : RemoteStore by remote.store {
            override fun upload(path: String, source: File): Remote<Unit> = Remote.Failed(507, "full", null)
        }

        assertEquals(1, sync(phone, failing).upload(SELF) { true })

        assertEquals(old, heldFor(HANDWRITING))
        assertTrue(held().none { "/$OTHER." in it })
    }

    @Test
    fun aHalfSentCopyIsSentAgain() {
        val phone = models.full()
        upload(phone)
        val path = heldFor(MODEL)
        val whole = remote.files.getValue(path)
        remote.files[path] = whole.copyOf(whole.size / 2)
        remote.calls.clear()

        assertEquals(0, upload(phone))

        assertEquals(1, sent().size)
        assertEquals(whole.size, remote.files.getValue(heldFor(MODEL)).size)
    }

    @Test
    fun modelsAreStillRestoredFromAServerThatDoesNotReportSizes() {
        upload(models.full())
        val unsized = object : RemoteStore by remote.store {
            override fun list(directory: String): Remote<List<RemoteEntry>> =
                Remote.Ok((remote.store.list(directory) as Remote.Ok).value.map { RemoteEntry(it.name, 0) })
        }
        val empty = models.store()

        assertEquals(ModelCounts(), sync(empty, unsized).restore(SELF))

        allInstalled(empty)
    }

    @Test
    fun nothingIsReadOrSentWhileTheNetworkIsNotAllowed() {
        assertEquals(0, sync(models.full()).upload(SELF) { false })
        assertEquals(emptyList<String>(), remote.calls)
    }

    @Test
    fun pruningSnapshotHistoryNeitherRemovesNorCountsStoredModels() {
        upload(models.full())
        val kept = held()
        val directory = DeviceDirectory(remote.store, SELF, scratch(), { 5_000_000L }, { 1L })
        remote.files["devices/$SELF/100-1.zip"] = ByteArray(1)

        directory.upload(scratch().write("a.zip", "x"), "A", keep = 1)

        assertEquals(kept, held())
        assertEquals(
            listOf("5000-1.zip"),
            DeviceCatalog(remote.store, SELF, scratch()).snapshots(SELF)!!.map {
                it.name
            }
        )
        val device = (directory.list() as Remote.Ok).value.single()
        val fetched = scratch().resolve("f")
        assertTrue(directory.fetch(device, fetched) is Remote.Ok)
        assertEquals("x", fetched.readText())
    }

    @Test
    fun whatIsStoredIsInstalledOnAnEmptyPhone() {
        upload(models.full())
        val empty = models.store()

        assertEquals(ModelCounts(), sync(empty).restore(SELF))

        allInstalled(empty)
    }

    @Test
    fun badUnknownOversizedAndStrayFilesAreCountedApartAndDoNotStopTheRest() {
        upload(models.full())
        val damaged = heldFor(MODEL)
        remote.files[damaged] = ByteArray(remote.files.getValue(damaged).size)
        val oversized = heldFor(SPEECH)
        val huge = ByteArray(3 shl 20)
        remote.files.remove(oversized)
        remote.files["$DIRECTORY/$SPEECH.${"0".repeat(64)}.${huge.size}.zip"] = huge
        remote.files["$DIRECTORY/from-a-newer-version.${"1".repeat(64)}.1.zip"] = ByteArray(1)
        remote.files["$DIRECTORY/notes.txt"] = ByteArray(1)
        remote.calls.clear()
        val empty = models.store()

        assertEquals(ModelCounts(failed = 2, unknown = 2), sync(empty).restore(SELF))

        assertEquals(models.phrases, empty.text(OTHER, "phrases.msd"))
        assertEquals("strokes of mine", empty.text(HANDWRITING, "model"))
        assertEquals(ResourceState.Absent, empty.state(MODEL))
        assertEquals(ResourceState.Absent, empty.state(SPEECH))
        assertTrue(remote.calls.none { it.startsWith("get $DIRECTORY/$SPEECH.") })
    }

    @Test
    fun anOlderCopyThatNoLongerVerifiesDoesNotHideAGoodOne() {
        upload(models.full())
        val bad = ByteArray(10)
        val good = remote.files.toMap()
        remote.files.clear()
        remote.files["$DIRECTORY/$MODEL.${"0".repeat(64)}.${bad.size}.zip"] = bad
        remote.files.putAll(good)
        val empty = models.store()

        assertEquals(ModelCounts(), sync(empty).restore(SELF))

        allInstalled(empty)
    }

    @Test
    fun resourcesThereIsNoRoomForAreCountedAsSuchWithoutBeingDownloaded() {
        upload(models.full())
        remote.calls.clear()

        assertEquals(ModelCounts(noSpace = 4), sync(models.store(), space = 0).restore(SELF))

        assertTrue(remote.calls.none { it.startsWith("get ") })
    }

    @Test
    fun aResourceAlreadyDownloadingIsCountedAsSuch() {
        upload(models.full())
        var counted: ModelCounts? = null
        lateinit var phone: OptionalResources
        phone = models.store()
        phone.import(
            OTHER,
            object : java.io.InputStream() {
                override fun read(): Int {
                    if (counted == null) counted = sync(phone).restore(SELF)
                    return -1
                }
            }
        )

        assertEquals(ModelCounts(busy = 1), counted)
    }

    @Test
    fun aRestoredModelReplacesABrokenOneOnThePhone() {
        upload(models.full())
        val phone = models.full()
        phone.ready(MODEL)!!.file("sc.lm").writeText("rotten ".repeat(100))

        assertEquals(ModelCounts(), sync(phone).restore(SELF))

        assertEquals(models.language, phone.text(MODEL, "sc.lm"))
    }

    @Test
    fun aRestoreKilledBetweenResourcesIsFinishedByRunningItAgain() {
        upload(models.full())
        val root = scratch()
        val working = scratch()
        val interrupted = models.store(root)
        val installed = models.catalog.map { spec -> interrupted.observe(spec.id) { throw OutOfMemoryError() } }
        assertThrows(OutOfMemoryError::class.java) { sync(interrupted, scratchDirectory = working).restore(SELF) }
        installed.forEach { it.close() }
        assertEquals(1, models.catalog.count { interrupted.ready(it.id) != null })

        val restarted = models.store(root)
        assertEquals(ModelCounts(), sync(restarted, scratchDirectory = working).restore(SELF))

        allInstalled(restarted)
    }

    @Test
    fun aListThatCannotBeReadIsSaidSo() {
        remote.failing.add("list $DIRECTORY")

        assertEquals(ModelCounts(unlisted = true), sync(models.store()).restore(SELF))
        assertEquals(4, upload(models.full()))
    }

    private fun roundTrip(store: RemoteStore) {
        val phone = models.full()
        assertEquals(0, sync(phone, store).upload(SELF) { true })
        assertEquals(0, sync(phone, store).upload(SELF) { true })
        val empty = models.store()
        assertEquals(ModelCounts(), sync(empty, store).restore(SELF))
        allInstalled(empty)
    }

    @Test
    fun webDavKeepsAndReturnsTheModels() {
        val files = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()
        var puts = 0
        FakeServer { exchange ->
            val path = exchange.request.target
            when (exchange.request.method) {
                "MKCOL" -> exchange.respond(201)

                "PUT" -> {
                    puts++
                    files[path] = exchange.request.body
                    exchange.respond(201)
                }

                "GET" -> files[path]?.let { exchange.respond(200, it) } ?: exchange.respond(404)

                "PROPFIND" -> {
                    val directory = path.trimEnd('/') + "/"
                    val listed = files.entries
                        .filter { it.key.startsWith(directory) && '/' !in it.key.removePrefix(directory) }
                        .joinToString("") {
                            "<response><href>${it.key}</href><getcontentlength>${it.value.size}</getcontentlength></response>"
                        }
                    exchange.respond(207, "<multistatus>$listed</multistatus>")
                }

                else -> exchange.respond(405)
            }
        }.use { server ->
            val sent = Sent()
            roundTrip(WebDavStore.create("${server.url}/root", "", "msime-android", sent::send)!!)
            assertEquals(4, puts)
            assertTrue(files.keys.all { it.startsWith("/root/msime-android/$DIRECTORY/") })
        }
    }

    @Test
    fun s3KeepsAndReturnsTheModels() {
        val files = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()
        var puts = 0
        FakeServer { exchange ->
            val target = exchange.request.target
            val path = target.substringBefore('?')
            when {
                exchange.request.method == "PUT" -> {
                    puts++
                    files[path] = exchange.request.body
                    exchange.respond(200)
                }

                "list-type=2" in target -> {
                    val prefix = URLDecoder.decode(target.substringAfter("prefix=").substringBefore('&'), "UTF-8")
                    val listed = files.entries.filter { it.key.removePrefix("/bkt/").startsWith(prefix) }
                        .joinToString("") {
                            "<Contents><Key>${it.key.removePrefix(
                                "/bkt/"
                            )}</Key><Size>${it.value.size}</Size></Contents>"
                        }
                    exchange.respond(
                        200,
                        "<ListBucketResult><IsTruncated>false</IsTruncated>$listed</ListBucketResult>"
                    )
                }

                else -> files[path]?.let { exchange.respond(200, it) } ?: exchange.respond(404)
            }
        }.use { server ->
            val sent = Sent()
            sent.vault.save("sync.s3_access_key", "AKID", server.url)
            sent.vault.save("sync.s3_secret_key", "secret", server.url)
            val config = S3Config(server.url, "bkt", "eu-west-1", true)
            roundTrip(S3Store.create(config, listOf("msime-android"), sent::send) { 0L }!!)
            assertEquals(4, puts)
        }
    }
}

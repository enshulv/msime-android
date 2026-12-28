package app.msime.android.services.sync

import android.content.Context
import android.text.format.Formatter
import app.msime.android.core.MsimeEngine
import app.msime.android.credentials.CredentialStatus
import app.msime.android.credentials.CredentialStore
import app.msime.android.data.backup.BackupContent
import app.msime.android.data.backup.BackupLocations
import app.msime.android.data.backup.BackupRepository
import app.msime.android.data.backup.DictionaryImport
import app.msime.android.data.backup.DictionaryPort
import app.msime.android.data.backup.ModelCounts
import app.msime.android.data.backup.Refill
import app.msime.android.data.backup.Restore
import app.msime.android.data.backup.RestoreMode
import app.msime.android.data.backup.RestoreStep
import app.msime.android.data.backup.SkinCounts
import app.msime.android.data.backup.SkinsPort
import app.msime.android.data.backup.Written
import app.msime.android.engine.Departure
import app.msime.android.engine.leave
import app.msime.android.home.SyncActivity
import app.msime.android.home.confirm
import app.msime.android.home.decline
import app.msime.android.home.describeSync
import app.msime.android.home.describeUpload
import app.msime.android.home.dialog
import app.msime.android.home.dialogText
import app.msime.android.home.screen
import app.msime.android.home.tap
import app.msime.android.ime.DownloadedLanguageModel
import app.msime.android.ime.LanguageModelFeature
import app.msime.android.ime.TINY_LANGUAGE_MODEL
import app.msime.android.net.FailureKind
import app.msime.android.net.FakeServer
import app.msime.android.net.NetRefusal
import app.msime.android.net.NetRequest
import app.msime.android.net.NetResult
import app.msime.android.net.belongsTo
import app.msime.android.net.save
import app.msime.android.resources.FetchResult
import app.msime.android.resources.LANGUAGE_MODEL
import app.msime.android.resources.OptionalResources
import app.msime.android.resources.ResourceFetcher
import app.msime.android.resources.ResourceSpec
import app.msime.android.resources.ResourceState
import app.msime.android.resources.resourceCatalog
import app.msime.android.services.Backups
import app.msime.android.services.ModelBackup
import app.msime.android.services.SECRET_ADDRESSES
import app.msime.android.services.SecretBindings
import app.msime.android.services.SecretSave
import app.msime.android.settings.SettingCatalog
import app.msime.android.settings.SettingControl
import app.msime.android.settings.SettingEntry
import app.msime.android.settings.SettingScope
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.SettingsTransfer
import app.msime.android.testing.FakeContext
import java.io.File
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

private class DavServer : AutoCloseable {
    val files = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()
    var gate: CountDownLatch? = null
    var refused: String? = null
    val fetched = java.util.concurrent.CopyOnWriteArrayList<String>()
    val server = FakeServer { exchange ->
        val request = exchange.request
        val path = request.target
        gate?.await(5, TimeUnit.SECONDS)
        when (request.method) {
            "MKCOL" -> exchange.respond(201)

            "PUT" -> if (refused != null && refused!! in path) {
                exchange.respond(507)
            } else {
                files[path] = request.body
                exchange.respond(201)
            }

            "GET" -> files[path]?.also { fetched.add(path) }?.let { exchange.respond(200, it) } ?: exchange.respond(404)

            "DELETE" -> {
                files.remove(path)
                exchange.respond(204)
            }

            "PROPFIND" -> {
                val directory = path.trimEnd('/') + "/"
                val body = files.keys
                    .filter { it.startsWith(directory) && '/' !in it.removePrefix(directory) }
                    .joinToString("") {
                        "<response><href>$it</href><getcontentlength>${files[it]?.size}</getcontentlength></response>"
                    }
                exchange.respond(207, "<multistatus>$body</multistatus>")
            }

            else -> exchange.respond(405)
        }
    }

    override fun close() = server.close()
}

private fun SyncService.save(key: String, value: String) = saveSecret(key, value, secretTarget(key)) == SecretSave.SAVED

private class Words : DictionaryPort {
    val imported = mutableListOf<String>()

    override fun export(directory: File) = true

    override fun import(files: List<File>): DictionaryImport {
        imported.addAll(files.map { it.readText() })
        return DictionaryImport.DONE
    }
}

private class Skins : SkinsPort {
    var leftOut = 0

    override fun export(directory: File): Int {
        File(directory, "index.json").writeText("[]")
        return leftOut
    }

    override fun restorer(mode: RestoreMode): (File?, Boolean) -> SkinCounts = { _, _ -> SkinCounts() }
}

private val ENDPOINT =
    SettingEntry(
        "x.endpoint", "x.endpoint", "x", SettingScope.APP,
        SettingControl.Text(
            ""
        ),
        null, "", "", emptyList(), "", ""
    )

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncServiceTest {
    private val dav = DavServer()

    private class Phone(
        url: String,
        name: String,
        addresses: Map<String, (SettingsStore) -> String> = SECRET_ADDRESSES
    ) {
        val context = FakeContext()
        val store = SettingsStore(context)
        val values get() = context.preferences("msime_settings").values
        val files = scratch()
        val words = Words()
        val skins = Skins()
        val credentials = CredentialStore(scratch(), PlainCipher)
        val sent = mutableListOf<NetRequest>()
        private val client = netClient(credentials)
        var now = 5_000_000L
        val repository = BackupRepository(
            SettingsTransfer(store, { it() }, SettingCatalog.entries + ENDPOINT),
            BackupLocations(files, scratch()),
            SecretBindings(credentials, store, addresses),
            null,
            null,
            words,
            skins = skins
        )
        val service = SyncService(
            settings = store,
            credentials = credentials,
            backup = repository,
            identity = DeviceIdentity(files.resolve("sync/device_id")),
            journal = SyncJournal(files.resolve("sync/last_failure")),
            scratch = scratch(),
            deviceName = name,
            connect = { cancellation ->
                { request ->
                    sent.add(request)
                    client.execute(request, cancellation)
                }
            },
            clock = { now },
            random = { sent.size.toLong() }
        )

        init {
            values["sync.enabled"] = true
            values["sync.backend"] = "webdav"
            values["sync.webdav_url"] = url
        }
    }

    private fun phone(name: String = "A") = Phone("${dav.server.url}/root", name)

    private val model = Base64.getDecoder().decode(TINY_LANGUAGE_MODEL)
    private val sharedResources = Class.forName("app.msime.android.resources.AppResourcesKt")
        .getDeclaredField("shared")
        .also { it.isAccessible = true }

    private val sharedService = SyncServices::class.java.getDeclaredField("instance").also { it.isAccessible = true }

    private fun newPhoneResources(): OptionalResources {
        val listed = resourceCatalog.first { it.id == LANGUAGE_MODEL }
        val spec = ResourceSpec(
            id = listed.id,
            name = listed.name,
            purpose = listed.purpose,
            version = listed.version,
            url = listed.url,
            bytes = model.size.toLong(),
            sha256 = MessageDigest.getInstance("SHA-256").digest(model).joinToString("") { "%02x".format(it) },
            licence = listed.licence,
            attribution = listed.attribution,
            unpack = listed.unpack
        )
        val fetcher = ResourceFetcher { _, _, _, _ -> FetchResult.FAILED }
        val direct = Executor { it.run() }
        return OptionalResources(scratch(), listOf(spec), fetcher, { false }, direct, direct)
            .also { sharedResources.set(null, it) }
    }

    private fun realService(
        includeModels: Boolean,
        resources: OptionalResources,
        metered: Boolean = false
    ): SyncService {
        val application = RuntimeEnvironment.getApplication()
        val settings = SettingsStore(application)
        settings.setBool("sync.enabled", true)
        settings.setString("sync.backend", "webdav")
        settings.setString("sync.webdav_url", "${dav.server.url}/root")
        settings.setBool("sync.include_models", includeModels)
        val credentials = CredentialStore(scratch(), PlainCipher)
        val client = netClient(credentials)
        val directory = scratch()
        return SyncService(
            settings = settings,
            credentials = credentials,
            backup = Backups.create(application, SecretBindings(credentials, settings)),
            identity = DeviceIdentity(application.filesDir.resolve("sync-test-device")),
            journal = SyncJournal(directory.resolve("last_failure")),
            scratch = scratch(),
            deviceName = "A",
            connect = { cancellation -> { request -> client.execute(request, cancellation) } },
            clock = { 5_000_000L },
            random = { 1L },
            models = ModelBackup(resources),
            metered = { metered }
        )
    }

    private fun installedPhone() = newPhoneResources().apply { import(LANGUAGE_MODEL, model.inputStream()) }

    private fun storedModels() = dav.files.keys.filter { "/models/" in it }

    private fun snapshotEntries() = dav.files.entries.single { it.key.endsWith(".zip") && "/models/" !in it.key }
        .let { entry ->
            ZipInputStream(entry.value.inputStream()).use { zip -> generateSequence { zip.nextEntry?.name }.toList() }
        }

    private fun restoredOnANewPhone(includeModels: Boolean): Pair<Restore.Done, OptionalResources> {
        val empty = newPhoneResources()
        val replacement = realService(includeModels, empty)
        val device = (replacement.devices() as SyncOutcome.Done).value.single()
        return (replacement.restore(device) as SyncOutcome.Done).value as Restore.Done to empty
    }

    private fun firstSentence(resources: OptionalResources): String {
        val engine = MsimeEngine()
        engine.init(File("src/main/assets/dict/pinyin.msd").absolutePath, "", "")
        LanguageModelFeature(engine, DownloadedLanguageModel(resources), { it.run() }, { it.run() })
        engine.leave(Departure.CANCELLED)
        for (letter in "tashiyigehenhaoderen") engine.inputLetter(letter)
        return engine.candidates().first { it.source == "sentence" }.text.also { engine.close() }
    }

    @Test
    fun theModelIsStoredBesideTheSnapshotAndInstalledOnANewPhone() {
        assertTrue(realService(true, installedPhone()).upload() is SyncOutcome.Done)
        assertTrue("${snapshotEntries()}", snapshotEntries().none { it.startsWith("models/") })
        assertEquals(1, storedModels().size)

        val (done, phone) = restoredOnANewPhone(includeModels = true)

        assertEquals(ModelCounts(), done.models)
        assertTrue("${phone.state(LANGUAGE_MODEL)}", phone.state(LANGUAGE_MODEL) is ResourceState.Installed)
        assertEquals("它是一个很好的人", firstSentence(phone))
    }

    @Test
    fun withTheModelSwitchOffNoModelIsSentAnywhere() {
        assertTrue(realService(false, installedPhone()).upload() is SyncOutcome.Done)
        assertTrue(snapshotEntries().none { it.startsWith("models/") })
        assertEquals(emptyList<String>(), storedModels())

        val (_, phone) = restoredOnANewPhone(includeModels = false)

        assertEquals(ResourceState.Absent, phone.state(LANGUAGE_MODEL))
        assertEquals("他是一个很好的人", firstSentence(phone))
    }

    @Test
    fun aModelThatCannotBeSentLeavesTheUserDataUploadedAndRestorable() {
        dav.refused = "/models/"
        val service = realService(true, installedPhone())

        val outcome = service.upload(automatic = true)

        assertEquals(Written(modelsFailed = 1), (outcome as SyncOutcome.Done).value)
        assertEquals(1, service.lastFailure()?.modelsFailed)
        sharedService.set(SyncServices, RuntimeEnvironment.getApplication() as Context to service)
        val page = Robolectric.buildActivity(SyncActivity::class.java).setup().get()
        assertTrue("${page.screen()}", page.says("设置和词库已经上传，有 1 项"))
        assertFalse("${page.screen()}", page.says("自动上传失败"))
        val (done, _) = restoredOnANewPhone(includeModels = true)
        assertEquals(emptyList<RestoreStep>(), done.failed)
        assertEquals(ModelCounts(), done.models)
    }

    @Test
    fun anAutomaticUploadOnAMeteredNetworkSendsUserDataAndHoldsTheModels() {
        val phone = installedPhone()
        val metered = realService(true, phone, metered = true)

        assertEquals(Written(), (metered.upload(automatic = true) as SyncOutcome.Done).value)
        assertEquals(emptyList<String>(), storedModels())
        assertTrue(snapshotEntries().isNotEmpty())

        dav.files.keys.removeIf { it.endsWith(".zip") }
        assertTrue(metered.upload() is SyncOutcome.Done)
        assertEquals(1, storedModels().size)
    }

    private fun fetchedModels() = dav.fetched.filter { "/models/" in it }

    private class MeteredRestore(val service: SyncService, val device: SyncDevice, val phone: OptionalResources)

    private fun uploadedThenOnAMeteredPhone(sameDevice: Boolean = false): MeteredRestore {
        assertTrue(realService(true, installedPhone()).upload() is SyncOutcome.Done)
        if (!sameDevice) RuntimeEnvironment.getApplication().filesDir.resolve("sync-test-device").delete()
        val empty = newPhoneResources()
        val replacement = realService(true, empty, metered = true)
        val device = (replacement.devices() as SyncOutcome.Done).value.single()
        return MeteredRestore(replacement, device, empty)
    }

    private fun restored(service: SyncService, device: SyncDevice) =
        (service.restore(device) as SyncOutcome.Done).value as Restore.Done

    @Test
    fun onAMeteredNetworkARestoreBringsBackUserDataAndSaysHowMuchTheModelsWouldTake() {
        val metered = uploadedThenOnAMeteredPhone()

        val done = restored(metered.service, metered.device)

        assertEquals(dav.files.getValue(storedModels().single()).size.toLong(), done.modelsWaiting)
        assertEquals(emptyList<RestoreStep>(), done.failed)
        assertEquals(ModelCounts(), done.models)
        assertEquals(emptyList<String>(), fetchedModels())
        assertEquals(ResourceState.Absent, metered.phone.state(LANGUAGE_MODEL))

        assertEquals(SyncOutcome.Done(ModelCounts()), metered.service.restoreModels(metered.device))
        assertTrue(metered.phone.state(LANGUAGE_MODEL) is ResourceState.Installed)
    }

    @Test
    fun aMeteredRestoreWithNothingToDownloadDoesNotAsk() {
        val phone = installedPhone()
        assertTrue(realService(true, phone).upload() is SyncOutcome.Done)
        val service = realService(true, phone, metered = true)
        val device = (service.devices() as SyncOutcome.Done).value.single()

        assertEquals(0L, restored(service, device).modelsWaiting)
        assertEquals(emptyList<String>(), fetchedModels())
    }

    private fun await(what: String, reached: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20)
        while (true) {
            ShadowLooper.idleMainLooper()
            if (reached()) return
            assertTrue(what, System.nanoTime() < end)
            Thread.sleep(10)
        }
    }

    private fun offeredOnScreen(metered: MeteredRestore): SyncActivity {
        sharedService.set(SyncServices, RuntimeEnvironment.getApplication() as Context to metered.service)
        val page = Robolectric.buildActivity(SyncActivity::class.java).setup().get()
        page.tap("刷新设备")
        await("no device list") { dialog()?.listView?.adapter != null }
        dialog()!!.listView.performItemClick(null, 0, 0)
        ShadowLooper.idleMainLooper()
        confirm()
        await("no question") { dialog() != null && "按流量计费" in dialogText() }
        return page
    }

    private fun SyncActivity.says(part: String) = screen().any { part in it }

    @Test
    fun theSyncPageAsksWithTheSizeAndDownloadsWhenToldTo() {
        val metered = uploadedThenOnAMeteredPhone()
        val page = offeredOnScreen(metered)
        val size = Formatter.formatFileSize(page, dav.files.getValue(storedModels().single()).size.toLong())
        assertTrue(dialogText(), size in dialogText() && "现在下载" in dialogText())
        assertTrue("${page.screen()}", page.says("导入完成"))
        assertEquals(emptyList<String>(), fetchedModels())

        confirm()

        await("not installed") { page.says("模型和词典已经下载装好") }
        assertTrue(metered.phone.state(LANGUAGE_MODEL) is ResourceState.Installed)
    }

    @Test
    fun turningTheDownloadDownSaysHowToGetTheModelsLater() {
        val metered = uploadedThenOnAMeteredPhone()
        val page = offeredOnScreen(metered)
        assertTrue(dialogText(), "只恢复设置与用户词" in dialogText())

        decline()

        assertTrue("${page.screen()}", page.says("再恢复一次「A」"))
        assertTrue("${page.screen()}", page.says("导入完成"))
        assertEquals(emptyList<String>(), fetchedModels())
        assertEquals(ResourceState.Absent, metered.phone.state(LANGUAGE_MODEL))
    }

    @Test
    fun turningDownThisPhonesOwnModelsWarnsThatTheNextUploadRemovesThem() {
        val page = offeredOnScreen(uploadedThenOnAMeteredPhone(sameDevice = true))

        decline()

        assertTrue("${page.screen()}", page.says("在本机删掉过、应用里能重新下载的"))
    }

    @Test
    fun theAnnouncedContentsNameTheModelsOnlyWithTheSwitchOn() {
        assertTrue(BackupContent.MODELS in realService(true, installedPhone()).contents())
        assertFalse(BackupContent.MODELS in realService(false, installedPhone()).contents())
    }

    @After
    fun close() {
        sharedResources.set(null, null)
        sharedService.set(SyncServices, null)
        dav.close()
    }

    @Test
    fun nothingIsSentWhileDisabledOrWithoutABackend() {
        val phone = phone()
        for ((key, value) in listOf("sync.enabled" to false, "sync.backend" to "off", "sync.backend" to "bogus")) {
            val saved = phone.values[key]
            phone.values[key] = value
            assertEquals(SyncOutcome.Disabled, phone.service.upload())
            assertEquals(SyncOutcome.Disabled, phone.service.devices())
            phone.values[key] = saved!!
        }
        assertTrue(phone.sent.isEmpty())
    }

    @Test
    fun aMissingAddressNamesWhatIsMissing() {
        val phone = phone().apply { values["sync.webdav_url"] = "" }
        assertEquals(SyncOutcome.Missing(listOf("sync.webdav_url")), phone.service.upload())
        phone.values["sync.backend"] = "s3"
        phone.values["sync.s3_endpoint"] = "https://s3"
        assertEquals(
            SyncOutcome.Missing(listOf("sync.s3_bucket", "sync.s3_access_key", "sync.s3_secret_key")),
            phone.service.upload()
        )
        assertTrue(phone.sent.isEmpty())
    }

    @Test
    fun skinsAreUploadedAndNamedOnlyWhileTheirSwitchIsOn() {
        val phone = phone()
        fun uploaded(): List<String> {
            phone.now += 1_000
            assertEquals(SyncOutcome.Done(Written()), phone.service.upload())
            val latest = dav.files.keys.filter { it.endsWith(".zip") }.maxOf { it }
            val bytes = dav.files.getValue(latest)
            return ZipInputStream(bytes.inputStream()).use { zip ->
                generateSequence { zip.nextEntry }.map { it.name }.toList()
            }
        }

        assertTrue(uploaded().none { it.startsWith("skins/") })
        assertFalse(BackupContent.SKINS in phone.service.contents())

        phone.values["sync.include_skins"] = true

        assertTrue("skins/index.json" in uploaded())
        assertTrue(BackupContent.SKINS in phone.service.contents())
    }

    @Test
    fun anUploadThatLeftSkinsOutSaysHowMany() {
        val phone = phone()
        phone.values["sync.include_skins"] = true
        phone.skins.leftOut = 2
        val screen = Robolectric.buildActivity(SyncActivity::class.java).create().get()

        val outcome = phone.service.upload()

        assertEquals(SyncOutcome.Done(Written(skinsLeftOut = 2)), outcome)
        assertTrue("2" in screen.describeUpload(outcome as SyncOutcome.Done))
    }

    @Test
    fun aPhoneUploadsAndAnotherRestoresIt() {
        val first = phone("first")
        first.values["opt_full_width"] = true
        first.files.write("custom_translations.txt", "mine")
        assertEquals(SyncOutcome.Done(Written()), first.service.upload())
        assertTrue(dav.files.keys.all { it.startsWith("/root/msime-android/devices/") })

        val second = phone("second")
        val devices = (second.service.devices() as SyncOutcome.Done).value
        assertEquals(listOf("first" to false), devices.map { it.name to it.isSelf })
        val restored = (second.service.restore(devices.single()) as SyncOutcome.Done).value
        assertTrue(restored is Restore.Done)
        assertEquals(true, second.values["opt_full_width"])
        assertEquals("mine", second.files.resolve("custom_translations.txt").readText())
        assertEquals("${dav.server.url}/root", second.values["sync.webdav_url"])
    }

    @Test
    fun aDamagedSnapshotIsReportedAndChangesNothing() {
        val first = phone()
        first.service.upload()
        val key = dav.files.keys.single { it.endsWith(".zip") }
        dav.files[key] = "broken".toByteArray()
        val second = phone()
        val device = (second.service.devices() as SyncOutcome.Done).value.single()
        val outcome = second.service.restore(device) as SyncOutcome.Done
        assertTrue(outcome.value is Restore.Rejected)
        assertFalse(second.files.resolve("backup-before-import").exists())
    }

    @Test
    fun anUploadHeldBackForWantOfARecordSaysWhy() {
        val phone = phone()
        val refusing = SyncService(
            settings = phone.store,
            credentials = phone.credentials,
            backup = phone.repository,
            identity = DeviceIdentity(phone.files.resolve("sync/device_id")),
            journal = SyncJournal(phone.files.resolve("sync/last_failure")),
            scratch = scratch(),
            deviceName = "A",
            connect = { { NetResult.Refused(NetRefusal.NEEDS_CONSENT) } },
            clock = { 1L },
            random = { 0L }
        )
        assertTrue(refusing.upload(automatic = true) is SyncOutcome.Failed)
        assertEquals("NEEDS_CONSENT", refusing.lastFailure()!!.reason)
    }

    @Test
    fun aFailedUploadIsRememberedUntilOneSucceeds() {
        val phone = phone()
        phone.values["sync.webdav_url"] = "http://127.0.0.1:1"
        assertTrue(phone.service.upload(automatic = true) is SyncOutcome.Failed)
        val failure = phone.service.lastFailure()!!
        assertEquals(5_000_000L, failure.atMillis)
        phone.values["sync.webdav_url"] = "${dav.server.url}/root"
        assertEquals(SyncOutcome.Done(Written()), phone.service.upload(automatic = true))
        assertEquals(null, phone.service.lastFailure())
    }

    @Test
    fun onlyOneOperationRunsAtATime() {
        val phone = phone()
        dav.gate = CountDownLatch(1)
        val running = thread { phone.service.upload() }
        assertTrue(dav.server.awaitRequests(1))
        assertEquals(SyncOutcome.Busy, phone.service.upload())
        assertEquals(SyncOutcome.Busy, phone.service.devices())
        dav.gate!!.countDown()
        running.join(10_000)
        assertTrue(phone.service.devices() is SyncOutcome.Done)
    }

    @Test
    fun theConnectionTestRunsBeforeSyncIsSwitchedOn() {
        val phone = phone().apply { values["sync.enabled"] = false }
        assertEquals(SyncOutcome.Done(ConnectionStatus.Connected), phone.service.test())
        assertTrue(phone.sent.all { it.connectionTest })
    }

    @Test
    fun windowsBackupsComeFromTheReadOnlyRootAndOnlyDictionariesAreRead() {
        val id = "0".repeat(32)
        val archive = app.msime.android.data.backup.zip(
            mapOf("dictionary/quanpin.txt" to "word", "config.ini" to "c")
        )
        dav.files["/root/msime/devices/$id.json"] =
            "{\"device_id\":\"$id\",\"hostname\":\"pc\",\"revision\":\"1-1\",\"uploaded_unix\":1,\"size\":1}"
                .toByteArray()
        dav.files["/root/msime/devices/$id/1-1.zip"] = archive.readBytes()
        val before = dav.files.keys.toSet()
        val phone = phone()
        val devices = (phone.service.windowsDevices() as SyncOutcome.Done).value
        assertEquals(listOf("pc"), devices.map { it.name })
        assertEquals(SyncOutcome.Done(DictionaryImport.DONE), phone.service.importWindows(devices.single()))
        assertEquals(listOf("word"), phone.words.imported)
        assertEquals(before, dav.files.keys.toSet())
        assertTrue(phone.sent.all { it.method == "GET" || it.method == "PROPFIND" })
    }

    @Test
    fun aPulledSnapshotThatMovesAnAddressNamesTheSecretsToFillInAgain() {
        val first = phone("first")
        first.values["x.endpoint"] = "https://new.example"
        first.service.upload()

        val addresses = mapOf<String, (SettingsStore) -> String>(
            "x.key" to { it.getString("x.endpoint", "").orEmpty() }
        )
        val second = Phone("${dav.server.url}/root", "second", addresses)
        second.values["x.endpoint"] = "https://old.example"
        assertTrue(second.credentials.save("x.key", "hunter2", "https://old.example"))
        val device = (second.service.devices() as SyncOutcome.Done).value.single()
        val restored = (second.service.restore(device) as SyncOutcome.Done).value as Restore.Done
        assertEquals("https://new.example", second.values["x.endpoint"])
        assertEquals(listOf(Refill("x.key", "new.example")), restored.refill)
    }

    @Test
    fun aSecretIsNotSentAfterTheServerAddressChanged() {
        val phone = phone()
        assertTrue(phone.service.save("sync.webdav_password", "hunter2"))
        DavServer().use { other ->
            phone.values["sync.webdav_url"] = "${other.server.url}/root"
            assertEquals(SecretState.OTHER_ADDRESS, phone.service.secretState("sync.webdav_password"))
            val outcome = phone.service.upload() as SyncOutcome.Failed
            assertEquals(FailureKind.CREDENTIAL_ORIGIN, outcome.failure.kind)
            assertTrue(other.server.requests.isEmpty())
        }
    }

    @Test
    fun aRestoredFileThatPointsElsewhereGetsNoSecret() {
        DavServer().use { other ->
            val source = scratch().resolve("foreign.zip")
            assertNotNull(Phone("${other.server.url}/root", "foreign").repository.write(source))

            val phone = phone()
            assertTrue(phone.service.save("sync.webdav_password", "hunter2"))
            val restored = phone.repository.restore(source, RestoreMode.FILE) as Restore.Done
            assertEquals(listOf("sync.webdav_password"), restored.refill.map { it.id })
            phone.values["sync.enabled"] = true
            val outcome = phone.service.upload() as SyncOutcome.Failed
            assertEquals(FailureKind.CREDENTIAL_ORIGIN, outcome.failure.kind)
            assertTrue(other.server.requests.isEmpty())
        }
    }

    @Test
    fun anEchoedKeyReachesNeitherTheRecordNorTheScreen() {
        val secret = "AKIDECHOEDSECRET"
        val replies = mapOf(
            "<Error><Code>InvalidAccessKeyId</Code><AWSAccessKeyId>$secret</AWSAccessKeyId></Error>" to
                "InvalidAccessKeyId",
            "<Error><Code>$secret</Code><Message>$secret</Message></Error>" to "",
            "plain $secret" to ""
        )
        val screen = Robolectric.buildActivity(SyncActivity::class.java).create().get()
        for ((body, code) in replies) {
            FakeServer { it.respond(403, body) }.use { server ->
                val phone = phone()
                phone.values["sync.backend"] = "s3"
                phone.values["sync.s3_endpoint"] = server.url
                phone.values["sync.s3_bucket"] = "bkt"
                assertTrue(phone.service.save("sync.s3_access_key", secret))
                assertTrue(phone.service.save("sync.s3_secret_key", "other"))
                val outcome = phone.service.upload(automatic = true) as SyncOutcome.Failed
                assertEquals(code, outcome.failure.detail)
                assertFalse(secret in phone.service.lastFailure()!!.reason)
                assertFalse(secret in screen.describeSync(outcome))
            }
        }
    }

    @Test
    fun aRegionHeaderThatIsNotARegionIsNotShown() {
        for ((header, shown) in listOf("ap-east-1" to "ap-east-1", "AKIDECHOEDSECRET" to null)) {
            FakeServer { it.respond(301, headers = listOf("x-amz-bucket-region: $header")) }.use { server ->
                val phone = phone()
                phone.values["sync.backend"] = "s3"
                phone.values["sync.s3_endpoint"] = server.url
                phone.values["sync.s3_bucket"] = "bkt"
                assertTrue(phone.service.save("sync.s3_access_key", "a"))
                assertTrue(phone.service.save("sync.s3_secret_key", "b"))
                assertEquals(SyncOutcome.Done(ConnectionStatus.WrongAddress(shown)), phone.service.test())
            }
        }
    }

    @Test
    fun virtualHostStyleKeysBelongToTheBucketHost() {
        val phone = phone()
        phone.values["sync.backend"] = "s3"
        phone.values["sync.s3_endpoint"] = "s3.example.com"
        phone.values["sync.s3_bucket"] = "bkt"
        phone.values["sync.s3_path_style"] = false
        assertTrue(phone.service.save("sync.s3_secret_key", "hunter2"))
        val stored = phone.credentials.status("sync.s3_secret_key") as CredentialStatus.Filled
        assertTrue(stored.belongsTo("https://bkt.s3.example.com"))
        assertFalse(stored.belongsTo("https://s3.example.com"))
    }

    @Test
    fun secretsAreKeptInTheCredentialStoreNotInSettings() {
        val phone = phone()
        assertTrue(phone.service.save("sync.webdav_password", "hunter2"))
        assertFalse(phone.values.values.contains("hunter2"))
        assertEquals(SecretState.FILLED, phone.service.secretState("sync.webdav_password"))
        phone.service.upload()
        assertTrue(dav.server.requests.all { "authorization" in it.headers })
        phone.service.save("sync.webdav_password", "")
        assertEquals(SecretState.EMPTY, phone.service.secretState("sync.webdav_password"))
    }

    @Test
    fun theS3RootIsThePrefixWithTheAndroidDirectory() {
        assertEquals(listOf("msime", "msime-android"), s3Root("/msime/", android = true))
        assertEquals(listOf("msime-android"), s3Root("", android = true))
        assertEquals(listOf("a", "Msime-Android"), s3Root("a/Msime-Android", android = true))
        assertEquals(listOf("msime"), s3Root("/msime/", android = false))
        assertEquals(emptyList<String>(), s3Root("", android = false))
    }

    @Test
    fun automaticUploadIntervalsAreNormalised() {
        for ((stored, minutes) in listOf(0 to 0, -5 to 0, 1 to 15, 14 to 15, 15 to 15, 100 to 100, 9999 to 1440)) {
            assertEquals(stored.toString(), minutes, uploadIntervalMinutes(stored))
        }
    }
}

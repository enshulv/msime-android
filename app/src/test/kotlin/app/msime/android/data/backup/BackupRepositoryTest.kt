package app.msime.android.data.backup

import app.msime.android.credentials.CredentialStore
import app.msime.android.net.save
import app.msime.android.services.SecretBindings
import app.msime.android.services.sync.PlainCipher
import app.msime.android.settings.SettingControl
import app.msime.android.settings.SettingEntry
import app.msime.android.settings.SettingScope
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.SettingsTransfer
import app.msime.android.testing.FakeContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private class Device(
    val userData: FakeUserData? = FakeUserData(),
    val skins: FakeSkins? = null,
    settingsWritable: Boolean = true
) {
    val context = FakeContext()
    val values get() = context.preferences("msime_settings").values
    val files = scratch()
    val models = FakeModels()
    val statistics = FakeStatistics()
    val dictionaries = FakeDictionaries()
    val vault = CredentialStore(scratch(), PlainCipher)
    private val catalog = listOf(
        "a.text" to SettingControl.Text(""),
        "sync.enabled" to SettingControl.Switch(false),
        "sync.webdav_url" to SettingControl.Text("")
    )
        .map { (key, control) ->
            val offline = if (key == "sync.enabled") "false" else ""
            SettingEntry(key, key, key, SettingScope.APP, control, null, "", "", emptyList(), "", "", offline)
        }
    val repository = BackupRepository(
        SettingsTransfer(SettingsStore(context), { if (settingsWritable) it() else throw IOException() }, catalog),
        BackupLocations(files, scratch()),
        SecretBindings(vault, SettingsStore(context)),
        userData,
        statistics,
        dictionaries,
        skins = skins,
        models = models
    )

    fun export(): File {
        val target = scratch().resolve("out.zip")
        val bytes = ByteArrayOutputStream()
        assertNotNull(repository.export(bytes))
        target.writeBytes(bytes.toByteArray())
        return target
    }
}

class FakeModels : ModelsPort {
    val offered = mutableListOf<String>()

    override fun restore(directory: File): ModelCounts {
        offered.addAll(directory.walk().filter { it.isFile }.map { it.name })
        return ModelCounts()
    }
}

private class FakeUserData : UserDataPort {
    val words = mutableSetOf<String>()
    var failExport = false
    var failMerge = false

    override fun clear(): Boolean {
        words.clear()
        return true
    }

    override fun export(directory: File): Boolean {
        if (failExport) return false
        if (words.isEmpty()) return true
        directory.put("snapshot.tsv", words.sorted().joinToString("\n"))
        directory.put("seeds/s.tsv", "seed")
        return true
    }

    override fun merge(snapshot: File, seeds: File): Boolean {
        if (failMerge) return false
        words.addAll(snapshot.readText().split("\n"))
        return true
    }
}

private class FakeSkins : SkinsPort {
    val held = mutableMapOf<String, String>()
    val restored = mutableListOf<Map<String, String>?>()
    var outcome = SkinCounts()
    var leftOut: Int? = 0
    var onRestorer: () -> Unit = {}
    val settingsRestored = mutableListOf<Boolean>()

    override fun export(directory: File): Int? {
        directory.put("index.json", "[]")
        held.forEach { (name, text) -> directory.put(name, text) }
        return leftOut
    }

    override fun restorer(mode: RestoreMode): (File?, Boolean) -> SkinCounts {
        onRestorer()
        return { directory, applied ->
            settingsRestored.add(applied)
            restored.add(
                directory?.listFiles().orEmpty().associate {
                    it.name to it.readText()
                }.takeIf { directory != null }
            )
            outcome
        }
    }
}

private class FakeStatistics : StatisticsPort {
    var json: String? = null

    override fun export(): String? = json

    override fun replace(text: String): Boolean {
        json = text
        return true
    }
}

private class FakeDictionaries : DictionaryPort {
    val imported = mutableListOf<String>()
    var exports: Map<String, String> = emptyMap()

    override fun export(directory: File): Boolean {
        exports.forEach { (name, text) -> directory.put(name, text) }
        return true
    }

    override fun import(files: List<File>): DictionaryImport {
        imported.addAll(files.map { "${it.name}=${it.readText()}" }.sorted())
        return DictionaryImport.DONE
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupRepositoryTest {
    private fun names(zip: File) = ZipFile(zip).use { z -> z.entries().asSequence().map { it.name }.toSet() }

    private fun source(): Device = Device().apply {
        values["a.text"] = "甲"
        values["sync.enabled"] = true
        userData!!.words.addAll(listOf("A", "B"))
        statistics.json = "{\"days\":[]}"
        files.put("custom_translations.txt", "t")
        files.put("shuangpin/custom/s.txt", "s")
        files.put("helpcode/custom/sub/h.txt", "h")
        files.put("user_dict.tsv.migrated", "old")
        files.put("quarantine/x", "bad")
        dictionaries.exports = mapOf("quanpin.txt" to "词")
    }

    @Test
    fun exportHoldsOnlyTheListedContent() {
        val names = names(source().export())
        assertEquals(
            setOf(
                "manifest.json", "settings.json", "userdata/snapshot.tsv", "userdata/seeds/s.tsv",
                "custom_translations.txt", "shuangpin/custom/s.txt", "helpcode/custom/sub/h.txt",
                "stats.json", "dictionary/quanpin.txt"
            ),
            names
        )
    }

    @Test
    fun emptyContentIsLeftOutAndNoBackupCarriesModels() {
        assertEquals(setOf("manifest.json", "settings.json"), names(Device().export()))
        assertTrue(names(source().export()).none { it.startsWith("models/") })
    }

    @Test
    fun restoringOnAnEmptyDeviceBringsEverythingBackWithSwitchesOff() {
        val archive = source().export()
        val target = Device()
        val done = target.repository.restore(archive, RestoreMode.FILE) as Restore.Done
        assertEquals(listOf("sync.enabled"), done.keptOff)
        assertTrue(done.failed.isEmpty())
        assertEquals("甲", target.values["a.text"])
        assertEquals(setOf("A", "B"), target.userData!!.words)
        assertEquals("{\"days\":[]}", target.statistics.json)
        assertEquals("s", target.files.resolve("shuangpin/custom/s.txt").readText())
        assertEquals("h", target.files.resolve("helpcode/custom/sub/h.txt").readText())
        assertTrue(target.dictionaries.imported.isEmpty())
    }

    @Test
    fun importingTwiceGivesTheSameResult() {
        val archive = source().export()
        val target = Device()
        repeat(2) { target.repository.restore(archive, RestoreMode.FILE) }
        assertEquals(setOf("A", "B"), target.userData!!.words)
        assertEquals("甲", target.values["a.text"])
    }

    @Test
    fun theDataBeforeAnImportIsCopiedAside() {
        val target = Device().apply {
            values["a.text"] = "before"
            userData!!.words.add("Z")
            files.put("custom_translations.txt", "mine")
            files.put("backup-before-import/stale", "stale")
        }
        val done = target.repository.restore(source().export(), RestoreMode.FILE) as Restore.Done
        val copy = done.copy!!
        assertEquals(target.files.resolve("backup-before-import"), copy)
        assertTrue(copy.resolve("settings.json").readText().contains("before"))
        assertEquals("mine", copy.resolve("custom_translations.txt").readText())
        assertEquals("Z", copy.resolve("userdata/snapshot.tsv").readText())
        assertFalse(copy.resolve("stale").exists())
    }

    @Test
    fun aRejectedArchiveChangesNothing() {
        val target = Device().apply { values["a.text"] = "before" }
        val entries = mapOf("settings.json" to "{\"a.text\":\"x\"}")
        val bad = zip(entries + ("settings.json" to "{}"), manifest(entries))
        val result = target.repository.restore(bad, RestoreMode.FILE) as Restore.Rejected
        assertEquals(ArchiveProblem.MISMATCH, result.problem)
        assertEquals("before", target.values["a.text"])
        assertFalse(target.files.resolve("backup-before-import").exists())
    }

    @Test
    fun whenTheCopyCannotBeMadeNothingIsChanged() {
        val target = Device().apply {
            values["a.text"] = "before"
            userData!!.failExport = true
        }
        assertTrue(target.repository.restore(source().export(), RestoreMode.FILE) is Restore.NotStarted)
        assertEquals("before", target.values["a.text"])
    }

    @Test
    fun aFailedStepIsReportedAndTheOthersStay() {
        val target = Device().apply { userData!!.failMerge = true }
        val done = target.repository.restore(source().export(), RestoreMode.FILE) as Restore.Done
        assertEquals(listOf(RestoreStep.USER_DATA), done.failed)
        assertEquals("甲", target.values["a.text"])
        assertEquals("t", target.files.resolve("custom_translations.txt").readText())
    }

    @Test
    fun userDataWithoutAStoreIsReportedNotDropped() {
        val target = Device(userData = null)
        val done = target.repository.restore(source().export(), RestoreMode.FILE) as Restore.Done
        assertEquals(listOf(RestoreStep.USER_DATA), done.failed)
    }

    @Test
    fun aDictionaryOnlyBackupIsImportedAsABatch() {
        val entries = mapOf("settings.json" to "{}", "dictionary/quanpin.txt" to "q")
        val target = Device()
        target.repository.restore(zip(entries), RestoreMode.FILE)
        assertEquals(listOf("quanpin.txt=q"), target.dictionaries.imported)
    }

    @Test
    fun localFilesAreOverwrittenByAFileImportAndKeptByASyncRestore() {
        val archive = source().export()
        val fromFile = Device().apply {
            files.put("shuangpin/custom/s.txt", "local")
            files.put("shuangpin/custom/extra.txt", "extra")
        }
        fromFile.repository.restore(archive, RestoreMode.FILE)
        assertEquals("s", fromFile.files.resolve("shuangpin/custom/s.txt").readText())
        assertEquals("extra", fromFile.files.resolve("shuangpin/custom/extra.txt").readText())

        val fromSync = Device().apply { files.put("shuangpin/custom/s.txt", "local") }
        fromSync.repository.restore(archive, RestoreMode.SYNC)
        assertEquals("local", fromSync.files.resolve("shuangpin/custom/s.txt").readText())
        assertEquals("t", fromSync.files.resolve("custom_translations.txt").readText())
    }

    @Test
    fun aSyncRestoreLeavesStatisticsAndOnlyAdoptsChangedSettings() {
        val target = Device().apply { statistics.json = "local" }
        target.repository.restore(source().export(), RestoreMode.SYNC)
        assertEquals("local", target.statistics.json)
        assertEquals("甲", target.values["a.text"])
        assertFalse("sync.enabled" in target.values)
    }

    @Test
    fun modelsInABackupGoToTheInstallerAndNotIntoAFile() {
        val target = Device()
        target.repository.restore(zip(mapOf("settings.json" to "{}", "models/m.bin" to "model")), RestoreMode.FILE)
        assertEquals(listOf("m.bin"), target.models.offered)
        assertFalse(target.files.resolve("models").exists())
    }

    @Test
    fun aWindowsBackupAsksForTheDictionaryImportFirst() {
        val entries = mapOf("dictionary/quanpin.txt" to "q", "config.ini" to "c")
        val archive = zip(entries)
        val target = Device()
        assertTrue(target.repository.restore(archive, RestoreMode.FILE) is Restore.WindowsBackup)
        assertTrue(target.dictionaries.imported.isEmpty())
        assertEquals(DictionaryImport.DONE, target.repository.importDictionaries(archive))
        assertEquals(listOf("quanpin.txt=q"), target.dictionaries.imported)
    }

    @Test
    fun aBackupWithoutDictionaryTextSaysSo() {
        val target = Device()
        val archive = zip(mapOf("config.ini" to "c"))
        assertEquals(DictionaryImport.NO_DICTIONARY, target.repository.importDictionaries(archive))
    }

    @Test
    fun aFailingExportWritesNothingToTheDestination() {
        val target = Device().apply { userData!!.failExport = true }
        val out = ByteArrayOutputStream()
        assertNull(target.repository.export(out))
        assertEquals(0, out.size())
    }

    @Test
    fun resettingSettingsLeavesUserDataAlone() {
        val target = Device().apply {
            values["a.text"] = "x"
            userData!!.words.add("A")
        }
        target.repository.resetSettings()
        assertFalse("a.text" in target.values)
        assertTrue("A" in target.userData!!.words)
    }

    @Test
    fun clearingUserDataGoesThroughTheStoreAndSaysSoWhenThereIsNone() {
        val target = Device().apply { userData!!.words.add("A") }
        assertTrue(target.repository.clearUserData())
        assertTrue(target.userData!!.words.isEmpty())
        assertFalse(Device(userData = null).repository.clearUserData())
    }

    @Test
    fun theAnnouncedContentsAreExactlyWhatCanBeStaged() {
        assertEquals(
            listOf(
                BackupContent.SETTINGS,
                BackupContent.USER_WORDS,
                BackupContent.STATISTICS,
                BackupContent.CUSTOM_FILES,
                BackupContent.DICTIONARY
            ),
            Device().repository.contents()
        )
        val without = Device(userData = null).repository
        assertFalse(BackupContent.USER_WORDS in without.contents())
        assertFalse(BackupContent.MODELS in without.contents())
    }

    @Test
    fun restoringAFileThatMovesAnAddressNamesTheSecretsToFillInAgain() {
        val source = Device().apply { values["sync.webdav_url"] = "https://new.example/dav" }.export()
        val target = Device().apply { values["sync.webdav_url"] = "https://old.example/dav" }
        assertTrue(target.vault.save("sync.webdav_password", "hunter2", "https://old.example/dav"))
        val restored = target.repository.restore(source, RestoreMode.FILE) as Restore.Done
        assertEquals(listOf(Refill("sync.webdav_password", "new.example")), restored.refill)

        val same = Device().apply { values["sync.webdav_url"] = "https://new.example/other" }
        assertTrue(same.vault.save("sync.webdav_password", "hunter2", "https://new.example/other"))
        assertEquals(emptyList<Refill>(), (same.repository.restore(source, RestoreMode.FILE) as Restore.Done).refill)
    }

    @Test
    fun skinsTravelUnderTheirOwnFolderAndComeBackToTheLibrary() {
        val source = Device(skins = FakeSkins().apply { held["1.json"] = "{}" })
        val archive = source.export()
        assertTrue(names(archive).containsAll(listOf("skins/index.json", "skins/1.json")))

        val target = Device(skins = FakeSkins().apply { outcome = SkinCounts(failed = 1, full = 2) })
        val result = target.repository.restore(archive, RestoreMode.FILE) as Restore.Done

        assertEquals(listOf(mapOf("index.json" to "[]", "1.json" to "{}")), target.skins!!.restored)
        assertEquals(1 to 2, result.skins.failed to result.skins.full)
        assertTrue(result.failed.isEmpty())
        assertTrue(BackupContent.SKINS in source.repository.contents())
    }

    @Test
    fun theLibraryIsAskedToRestoreBeforeSettingsChange() {
        val source = Device(skins = FakeSkins()).apply { values["a.text"] = "备份" }.export()
        val skins = FakeSkins()
        val target = Device(skins = skins).apply { values["a.text"] = "本机" }
        var seen: Any? = null
        skins.onRestorer = { seen = target.values["a.text"] }

        target.repository.restore(source, RestoreMode.FILE)

        assertEquals("本机", seen)
        assertEquals("备份", target.values["a.text"])
    }

    @Test
    fun theLibraryIsToldWhetherTheSettingsWereRestored() {
        val source = Device(skins = FakeSkins()).apply { values["a.text"] = "备份" }.export()
        val working = FakeSkins()
        val failing = FakeSkins()

        Device(skins = working).repository.restore(source, RestoreMode.FILE)
        val result = Device(skins = failing, settingsWritable = false).repository.restore(source, RestoreMode.FILE)

        assertEquals(listOf(true), working.settingsRestored)
        assertEquals(listOf(false), failing.settingsRestored)
        assertEquals(listOf(RestoreStep.SETTINGS), (result as Restore.Done).failed)
    }

    @Test
    fun skinsLeftOutAreReportedWithTheRestBackedUp() {
        val source = Device(skins = FakeSkins().apply { leftOut = 2 }).apply { values["a.text"] = "甲" }
        val bytes = ByteArrayOutputStream()

        assertEquals(Written(skinsLeftOut = 2), source.repository.export(bytes))

        val file = scratch().resolve("out.zip").apply { writeBytes(bytes.toByteArray()) }
        assertTrue("settings.json" in names(file))
    }

    @Test
    fun skinsThatCannotBeWrittenFailTheExport() {
        val source = Device(skins = FakeSkins().apply { leftOut = null })
        val out = ByteArrayOutputStream()

        assertNull(source.repository.export(out))
        assertEquals(0, out.size())
    }

    @Test
    fun aBackupWithoutSkinsRestoresAndSaysSoToTheLibrary() {
        val target = Device(skins = FakeSkins())

        target.repository.restore(Device().export(), RestoreMode.FILE)

        assertEquals(listOf<Map<String, String>?>(null), target.skins!!.restored)
    }

    @Test
    fun withoutALibraryASnapshotCarryingSkinsStillRestoresTheRest() {
        val archive = Device(skins = FakeSkins()).apply { values["a.text"] = "甲" }.export()
        val target = Device()

        val result = target.repository.restore(archive, RestoreMode.SYNC)

        assertTrue(result is Restore.Done)
        assertEquals("甲", target.values["a.text"])
    }

    @Test
    fun importedWubiTablesGoWithTheBackupButNotTheirHalfWrittenCopies() {
        val device = source()
        device.files.put("wubi/custom/wubi98.msd", "w")
        device.files.put("wubi/custom/wubixsj.msd.tmp", "half")
        val archive = device.export()
        assertEquals(setOf("wubi/custom/wubi98.msd"), names(archive).filter { it.startsWith("wubi/") }.toSet())
        val target = Device()
        target.repository.restore(archive, RestoreMode.FILE)
        assertEquals("w", target.files.resolve("wubi/custom/wubi98.msd").readText())
    }
}

package app.msime.android.home

import app.msime.android.credentials.CredentialStore
import app.msime.android.data.backup.BackupLocations
import app.msime.android.data.backup.BackupRepository
import app.msime.android.data.backup.PackCounts
import app.msime.android.data.backup.Restore
import app.msime.android.data.backup.RestoreMode
import app.msime.android.packs.PackKind
import app.msime.android.packs.PackStore
import app.msime.android.packs.commandManifest
import app.msime.android.packs.manifest
import app.msime.android.packs.pack
import app.msime.android.packs.phraseManifest
import app.msime.android.packs.soundManifest
import app.msime.android.packs.wave
import app.msime.android.services.SecretBindings
import app.msime.android.services.sync.PlainCipher
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.SettingsTransfer
import app.msime.android.testing.FakeContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipFile
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val ROOM = 1L shl 30

private class Phone(val files: File) {
    val store get() = PackStore.at(files)
    val backup get() = PackBackup(files)

    fun install(kind: PackKind, id: String, manifest: String, vararg others: Pair<String, ByteArray>) {
        store.directory(kind, id).pack(manifest, *others)
    }

    fun phrases(id: String, text: String = "示例路 2 号") = install(PackKind.PHRASE_TABLE, id, phraseManifest(id, text))

    fun sound(id: String) = install(PackKind.SOUND, id, soundManifest(id), "key.wav" to wave())

    fun helpcode(id: String, table: String) = install(
        PackKind.HELPCODE,
        id,
        manifest("helpcode", id, "[helpcode]\ntable = \"table.txt\""),
        "table.txt" to table.toByteArray()
    )

    fun text(kind: PackKind, id: String, name: String = "plugin.toml") =
        File(store.directory(kind, id), name).readText()

    fun ids(kind: PackKind) = store.installed(kind).map { it.id }

    fun on(kind: PackKind) = store.enabled(kind).map { it.id }

    fun shown() = store.listing().packs.map { it.id }

    fun leftovers() = File(files, "packs").walk()
        .filter { it.name.startsWith(".replaced-") || it.parentFile?.name == ".incoming" }
        .toList()
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class PackBackupTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context get() = RuntimeEnvironment.getApplication()

    private fun phone() = Phone(folder.newFolder())

    private fun Phone.taken(budget: Long = ROOM): Pair<File, Int> {
        val directory = folder.newFolder()
        return directory to backup.export(directory, budget)
    }

    private fun Phone.restore(directory: File, custom: File = folder.newFolder()) = backup.restore(directory, custom)

    private fun source() = phone().apply {
        phrases("alpha")
        phrases("beta")
        install(PackKind.COMMAND_TABLE, "sig", commandManifest())
        sound("tap")
        install(PackKind.MUSIC, "song", manifest("music", "song", ""), "song.ogg" to ByteArray(32))
        store.setEnabled(PackKind.PHRASE_TABLE, "beta", true)
        store.setEnabled(PackKind.PHRASE_TABLE, "alpha", true)
        store.setEnabled(PackKind.SOUND, "tap", true)
        store.reorder(listOf("sound/tap", "phrase_table/beta", "command_table/sig", "phrase_table/alpha"))
    }

    @Test
    fun anEmptyPhoneGetsThePacksWithTheirStateAndOrder() {
        val source = source()
        val (directory, leftOut) = source.taken()
        val target = phone()

        val counts = target.restore(directory)

        assertEquals(0, leftOut)
        assertEquals(PackCounts(), counts)
        assertEquals(listOf("beta", "alpha"), target.on(PackKind.PHRASE_TABLE))
        assertEquals(emptyList<String>(), target.on(PackKind.COMMAND_TABLE))
        assertEquals("tap", target.store.chosenSound())
        assertEquals(source.shown(), target.shown())
        assertEquals(source.text(PackKind.SOUND, "tap", "key.wav"), target.text(PackKind.SOUND, "tap", "key.wav"))
        assertTrue(File(target.store.directory(PackKind.MUSIC, "song"), "song.ogg").isFile)
    }

    @Test
    fun aPhoneWithoutPacksWritesNothingIntoTheBackup() {
        val (directory, leftOut) = phone().taken()

        assertEquals(0, leftOut)
        assertEquals(emptyList<File>(), directory.walk().filter { it.isFile }.toList())
    }

    @Test
    fun theSamePackAlreadyHereKeepsTheStateOfThisPhone() {
        val (directory, _) = source().taken()
        val target = phone().apply { phrases("alpha") }

        val counts = target.restore(directory)

        assertEquals(PackCounts(), counts)
        assertEquals(listOf("beta"), target.on(PackKind.PHRASE_TABLE))
    }

    @Test
    fun aDifferentPackWithTheSameIdStaysAsItIsAndIsCounted() {
        val (directory, _) = source().taken()
        val target = phone().apply { phrases("alpha", "本机的") }
        val before = target.text(PackKind.PHRASE_TABLE, "alpha")

        val counts = target.restore(directory)

        assertEquals(PackCounts(kept = 1), counts)
        assertEquals(before, target.text(PackKind.PHRASE_TABLE, "alpha"))
        assertEquals(listOf("beta"), target.on(PackKind.PHRASE_TABLE))
    }

    @Test
    fun aLocalPackThatCannotBeReadIsNotOverwritten() {
        val (directory, _) = source().taken()
        val target = phone().apply {
            store.directory(PackKind.PHRASE_TABLE, "alpha").pack(mapOf("plugin.toml" to "[".toByteArray()))
        }

        val counts = target.restore(directory)

        assertEquals(PackCounts(kept = 1), counts)
        assertEquals("[", target.text(PackKind.PHRASE_TABLE, "alpha"))
    }

    @Test
    fun theSoundChosenHereAndTheOrderHereStay() {
        val (directory, _) = source().taken()
        val target = phone().apply {
            sound("mine")
            phrases("zeta")
            store.setEnabled(PackKind.SOUND, "mine", true)
        }
        val here = target.shown()

        target.restore(directory)

        assertEquals("mine", target.store.chosenSound())
        assertEquals(here, target.shown().take(here.size))
        assertEquals(listOf("tap", "beta", "sig", "alpha"), target.shown().drop(here.size))
    }

    @Test
    fun theSystemSoundChosenHereStays() {
        val (directory, _) = source().taken()
        val target = phone().apply { store.setEnabled(PackKind.SOUND, "tap", false) }

        target.restore(directory)

        assertEquals(null, target.store.chosenSound())
    }

    @Test
    fun aChosenBuiltInSoundIsNotCarried() {
        val source = phone().apply {
            phrases("alpha")
            store.setEnabled(PackKind.SOUND, "msime-typewriter", true)
        }

        val (directory, _) = source.taken()

        assertFalse(File(directory, "state.json").readText().contains("msime-typewriter"))
    }

    @Test
    fun packsThatDoNotPassAreSkippedAndTheRestArrive() {
        val (directory, _) = source().taken()
        File(directory, "phrase_table/broken").pack(mapOf("plugin.toml" to "[".toByteArray()))
        File(directory, "phrase_table/latex-symbols").pack(phraseManifest("latex-symbols"))
        File(directory, "phrase_table/misnamed").pack(phraseManifest("other"))
        File(directory, "future_kind/x").pack(phraseManifest("x"))
        File(directory, "phrase_table/.hidden").pack(phraseManifest("hidden"))
        File(directory, "sound/stray").pack(soundManifest("stray"), "key.wav" to wave(), "a.exe" to ByteArray(1))
        File(directory, "music/huge").pack(manifest("music", "huge", ""), "a.ogg" to ByteArray((16 shl 20) + 1))
        val target = phone()

        val counts = target.restore(directory)

        assertEquals(PackCounts(skipped = 7), counts)
        assertEquals(listOf("beta", "alpha"), target.ids(PackKind.PHRASE_TABLE).sortedDescending())
        assertEquals(listOf("tap"), target.ids(PackKind.SOUND))
        assertFalse(File(target.files, "packs/phrase_table/latex-symbols").exists())
        assertFalse(File(target.files, "packs/music/huge").exists())
    }

    @Test
    fun tablesBeyondTheSixteenThatCanBeOnArriveTurnedOff() {
        val source = phone().apply {
            (10..13).forEach {
                phrases("in$it")
                store.setEnabled(PackKind.PHRASE_TABLE, "in$it", true)
            }
        }
        val (directory, _) = source.taken()
        val target = phone().apply {
            (10..23).forEach {
                phrases("own$it")
                store.setEnabled(PackKind.PHRASE_TABLE, "own$it", true)
            }
        }

        val counts = target.restore(directory)

        assertEquals(PackCounts(off = 2), counts)
        assertEquals(18, target.ids(PackKind.PHRASE_TABLE).size)
        assertEquals(listOf("in10", "in11"), target.on(PackKind.PHRASE_TABLE).takeLast(2))
        assertEquals(16, target.on(PackKind.PHRASE_TABLE).size)
    }

    @Test
    fun aPackThatCannotBeReadIsLeftOutOfTheBackup() {
        val source = source().apply {
            store.directory(PackKind.PHRASE_TABLE, "broken").pack(mapOf("plugin.toml" to "[".toByteArray()))
        }

        val (directory, leftOut) = source.taken()

        assertEquals(1, leftOut)
        assertFalse(File(directory, "phrase_table/broken").exists())
        assertTrue(File(directory, "phrase_table/alpha").isDirectory)
    }

    @Test
    fun packsThatDoNotFitTheRoomForThemAreLeftOut() {
        val source = phone().apply {
            phrases("alpha")
            install(PackKind.MUSIC, "song", manifest("music", "song", ""), "song.ogg" to ByteArray(4096))
        }

        val (directory, leftOut) = source.taken(budget = 1024)

        assertEquals(1, leftOut)
        assertTrue(File(directory, "phrase_table/alpha").isDirectory)
        assertFalse(File(directory, "music/song").exists())
    }

    @Test
    fun aPackThatCannotBePutInPlaceLeavesNoHalfOfItself() {
        val (directory, _) = source().taken()
        val target = phone().apply { phrases("zeta") }
        val store = PackStore(File(target.files, "packs")) { from, to ->
            to.name != "alpha" && from.renameTo(to)
        }

        val counts = PackBackup(target.files, store).restore(directory, folder.newFolder())

        assertEquals(1, counts.skipped)
        assertEquals(listOf("beta", "zeta"), target.ids(PackKind.PHRASE_TABLE).sorted())
        assertFalse(store.directory(PackKind.PHRASE_TABLE, "alpha").exists())
        assertEquals(emptyList<File>(), target.leftovers())
    }

    private fun custom(table: String) = folder.newFolder().apply { File(this, "codes.txt").writeText(table) }

    @Test
    fun theCopyOfAKeptHelpcodePackDoesNotReplaceTheOneHere() {
        val (directory, _) = phone().apply { helpcode("codes", "中=aa") }.taken()
        val target = phone().apply {
            helpcode("codes", "中=bb")
            File(files, "helpcode/custom").apply { mkdirs() }.resolve("codes.txt").writeText("中=bb")
        }
        val staged = custom("中=aa")

        val counts = target.restore(directory, staged)

        assertEquals(PackCounts(kept = 1), counts)
        assertFalse(File(staged, "codes.txt").exists())
    }

    @Test
    fun theCopyOfAKeptHelpcodePackFollowsThePackHereWhenThereIsNoneYet() {
        val (directory, _) = phone().apply { helpcode("codes", "中=aa") }.taken()
        val target = phone().apply { helpcode("codes", "中=bb") }
        val staged = custom("中=aa")

        target.restore(directory, staged)

        assertEquals("中=bb", File(staged, "codes.txt").readText())
    }

    @Test
    fun aCustomTableThatIsNotThePacksCopyIsRestoredAsBefore() {
        val (directory, _) = phone().apply { helpcode("codes", "中=aa") }.taken()
        val target = phone().apply { helpcode("codes", "中=bb") }
        val staged = custom("中=cc")

        target.restore(directory, staged)

        assertEquals("中=cc", File(staged, "codes.txt").readText())
    }

    private fun tableInUse(phone: Phone, id: String) = File(phone.files, "helpcode/custom/$id.txt")

    private fun usingHelpcode(table: String) = phone().apply {
        helpcode("codes", table)
        tableInUse(this, "codes").apply { parentFile!!.mkdirs() }.writeText(table)
    }

    private fun manifestVersion(backup: File) = ZipFile(backup).use { zip ->
        val text = zip.getInputStream(zip.getEntry("manifest.json")).readBytes().decodeToString()
        JSONObject(text).getInt("version")
    }

    @Test
    fun packsWhoseNamesABackupCannotHoldAreLeftOutAndTheRestIsExported() {
        val source = phone().apply {
            phrases("alpha")
            for (name in listOf("a:b", "c\\d", "Song", "song")) {
                install(PackKind.MUSIC, name, manifest("music", "song", ""), "song.ogg" to ByteArray(32))
            }
        }
        val bytes = ByteArrayOutputStream()

        val written = repository(source).export(bytes, false)

        assertEquals(3, written?.packsLeftOut)
        val target = phone()
        repository(target).restore(folder.newFile().apply { writeBytes(bytes.toByteArray()) }, RestoreMode.FILE)
        assertEquals(listOf("alpha"), target.ids(PackKind.PHRASE_TABLE))
        assertEquals(listOf("Song"), File(target.files, "packs/music").list()?.toList())
    }

    @Test
    fun aListRepeatingOnePackDoesNotCostThisPhoneItsState() {
        val (directory, _) = phone().apply { phrases("alpha") }.taken()
        val repeated = List(199_960) { "\"phrase_table/alpha\"" }.joinToString(",")
        File(directory, "state.json")
            .writeText("""{"format":1,"enabled":{},"order":[$repeated],"decided":[]}""")
        val target = phone().apply {
            (10..59).forEach { phrases("own$it") }
            store.setEnabled(PackKind.PHRASE_TABLE, "own10", true)
            store.reorder((10..59).map { "phrase_table/own$it" })
        }

        target.restore(directory)

        assertEquals(listOf("own10"), target.on(PackKind.PHRASE_TABLE))
        assertEquals(51, target.shown().size)
        assertEquals("alpha", target.shown().last())
    }

    @Test
    fun onlyABackupThatCarriesPacksAsksForANewerApp() {
        assertEquals(2, manifestVersion(export(phone().apply { phrases("alpha") })))
        assertEquals(1, manifestVersion(export(phone())))
    }

    @Test
    fun aRestoreKeepsTheTableInUseHereWhenTheBackupCarriesAnotherOfTheSameName() {
        val backup = export(usingHelpcode("中=aa"))
        val target = usingHelpcode("中=bb")

        val done = repository(target).restore(backup, RestoreMode.FILE) as Restore.Done

        assertEquals(PackCounts(kept = 1), done.packs)
        assertTrue(done.failed.isEmpty())
        assertEquals("中=bb", tableInUse(target, "codes").readText())
    }

    private fun repository(phone: Phone) = FakeContext().let { fake ->
        BackupRepository(
            SettingsTransfer(SettingsStore(fake), { it() }, emptyList()),
            BackupLocations(phone.files, File(phone.files, "models"), folder.newFolder()),
            SecretBindings(CredentialStore(folder.newFolder(), PlainCipher), SettingsStore(fake)),
            null,
            null,
            null,
            packs = phone.backup
        )
    }

    private fun export(phone: Phone): File {
        val bytes = ByteArrayOutputStream()
        repository(phone).export(bytes, false)
        return folder.newFile().apply { writeBytes(bytes.toByteArray()) }
    }

    @Test
    fun anExportedBackupBringsThePacksToAnotherPhoneAndTheSyncSnapshotCarriesNone() {
        val source = source()
        val target = phone()

        val done = repository(target).restore(export(source), RestoreMode.FILE) as Restore.Done
        val snapshot = folder.newFile()
        repository(source).write(snapshot, false, includeSkins = true)

        assertEquals(PackCounts(), done.packs)
        assertEquals(source.shown(), target.shown())
        assertFalse(ZipFile(snapshot).use { zip -> zip.entries().toList().any { it.name.startsWith("packs/") } })
    }

    @Test
    fun aBackupFromBeforePacksLeavesThePacksHereAlone() {
        val older = export(phone())
        val target = phone().apply {
            phrases("alpha")
            store.setEnabled(PackKind.PHRASE_TABLE, "alpha", true)
        }

        val done = repository(target).restore(older, RestoreMode.FILE) as Restore.Done

        assertEquals(PackCounts(), done.packs)
        assertTrue(done.failed.isEmpty())
        assertEquals(listOf("alpha"), target.on(PackKind.PHRASE_TABLE))
    }

    @Test
    fun theResultSaysHowManyPacksWereNotBroughtOver() {
        val done = Restore.Done(
            emptyList(),
            emptyList(),
            File("copy"),
            emptyList(),
            packs = PackCounts(skipped = 2, kept = 3, off = 4)
        )

        val text = context.describe(done)

        assertTrue("有 2 个插件包读不出或装不下，已跳过。" in text)
        assertTrue("有 3 个插件包本机已有同标识而内容不同的，保留本机的，没有装。" in text)
        assertTrue("有 4 个插件包装上了但没有启用：同时启用的数量已到上限。" in text)
    }

    @Test
    fun theExportSaysWhenPacksOrSkinsWereLeftOut() {
        assertEquals("备份已导出", context.describeExport(app.msime.android.data.backup.Written()))
        assertEquals(
            "已导出，但有 2 个插件包读不出或装不下，没有进备份。",
            context.describeExport(app.msime.android.data.backup.Written(packsLeftOut = 2))
        )
        assertEquals(
            "已导出，但有 1 套皮肤读不出，没有进备份。\n已导出，但有 2 个插件包读不出或装不下，没有进备份。",
            context.describeExport(app.msime.android.data.backup.Written(skinsLeftOut = 1, packsLeftOut = 2))
        )
    }
}

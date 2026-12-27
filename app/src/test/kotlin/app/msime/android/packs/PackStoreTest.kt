package app.msime.android.packs

import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PackStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val root by lazy { File(folder.root, "packs") }
    private val store by lazy { PackStore(root) }

    private fun archive(manifest: String, vararg files: Pair<String, ByteArray>): File {
        val items = listOf(item("plugin.toml", manifest)) + files.map { ZipItem(it.first, it.second) }
        return folder.newFile().writeZip(items)
    }

    private fun install(manifest: String, vararg files: Pair<String, ByteArray>): Pack {
        val staged = store.stage(archive(manifest, *files), "a.zip")
        staged.commit()
        return staged.pack
    }

    private fun ids(packs: List<Pack>) = packs.map { it.id }

    private fun refused(problem: PackProblem, manifest: String, vararg files: Pair<String, ByteArray>) {
        try {
            store.stage(archive(manifest, *files), "a.zip")
            fail("accepted")
        } catch (error: PackException) {
            assertEquals(error.message, problem, error.problem)
        }
    }

    private fun leftovers() = root.walk().filter { it.isDirectory && it.name.startsWith(".") }
        .flatMap { it.listFiles().orEmpty().asSequence() }.toList()

    @Test
    fun aNewPackIsInstalledTurnedOff() {
        install(phraseManifest())
        assertEquals(listOf("demo"), ids(store.installed(PackKind.PHRASE_TABLE)))
        assertEquals(emptyList<String>(), ids(store.enabled(PackKind.PHRASE_TABLE)))
        assertTrue(store.setEnabled(PackKind.PHRASE_TABLE, "demo", true))
        assertEquals(listOf("demo"), ids(PackStore(root).enabled(PackKind.PHRASE_TABLE)))
    }

    @Test
    fun aRefusedPackLeavesNothingBehind() {
        refused(PackProblem.RESERVED_ID, phraseManifest("latex-symbols"))
        refused(PackProblem.RESERVED_ID, soundManifest("default"), "key.wav" to wave())
        for (kind in listOf("music", "effect", "script")) refused(PackProblem.UNSUPPORTED_KIND, manifest(kind, "m", ""))
        refused(PackProblem.UNSUPPORTED_KIND, manifest("sound", "m", "mode = \"sequence\""))
        refused(PackProblem.FIELD, phraseManifest("A"))
        assertEquals(emptyList<String>(), ids(store.installed(PackKind.PHRASE_TABLE)))
        assertEquals(emptyList<File>(), leftovers())
    }

    @Test
    fun replacingKeepsTheStateAndDropsTheOldFiles() {
        install(phraseManifest())
        store.setEnabled(PackKind.PHRASE_TABLE, "demo", true)
        install(phraseManifest(), "README.txt" to ByteArray(3))
        val staged = store.stage(archive(phraseManifest(text = "示例路 3 号")), "a.zip")
        assertTrue(staged.replaces)
        staged.commit()
        assertEquals(
            "示例路 3 号",
            (store.enabled(PackKind.PHRASE_TABLE).single().content as PackContent.PhraseList).phrases.single().text
        )
        assertFalse(File(root, "phrase_table/demo/README.txt").exists())
        assertEquals(emptyList<File>(), leftovers())
    }

    @Test
    fun aDiscardedImportChangesNothing() {
        install(phraseManifest())
        val staged = store.stage(archive(phraseManifest(text = "另一段")), "a.zip")
        staged.discard()
        assertEquals(
            "示例路 2 号",
            (store.installed(PackKind.PHRASE_TABLE).single().content as PackContent.PhraseList).phrases.single().text
        )
        assertEquals(emptyList<File>(), leftovers())
    }

    @Test
    fun aReplacementCutOffBetweenTheRenamesKeepsTheOldPack() {
        install(phraseManifest())
        val installed = File(root, "phrase_table/demo")
        assertTrue(installed.renameTo(File(root, "phrase_table/.replaced-demo")))
        assertEquals(listOf("demo"), ids(PackStore(root).installed(PackKind.PHRASE_TABLE)))
        assertTrue(installed.isDirectory)
    }

    @Test
    fun aHalfWrittenImportNeverShows() {
        File(root, ".incoming/abc").pack(phraseManifest("half"))
        File(root, "phrase_table/.replaced-demo").pack(phraseManifest())
        File(root, "phrase_table/demo").pack(phraseManifest(text = "新的"))
        assertEquals(listOf("demo"), ids(PackStore(root).installed(PackKind.PHRASE_TABLE)))
        assertEquals(
            "新的",
            (
                PackStore(
                    root
                ).installed(PackKind.PHRASE_TABLE).single().content as PackContent.PhraseList
                ).phrases.single().text
        )
        assertEquals(emptyList<File>(), leftovers())
    }

    @Test
    fun atMostSixteenTablesAreOnAndTheNewestGoesLast() {
        for (index in 1..17) install(phraseManifest("p$index"))
        for (index in 1..16) assertTrue(store.setEnabled(PackKind.PHRASE_TABLE, "p$index", true))
        assertFalse(store.setEnabled(PackKind.PHRASE_TABLE, "p17", true))
        store.setEnabled(PackKind.PHRASE_TABLE, "p1", false)
        assertTrue(store.setEnabled(PackKind.PHRASE_TABLE, "p17", true))
        assertEquals("p17", ids(store.enabled(PackKind.PHRASE_TABLE)).last())
        assertEquals("p2", ids(store.enabled(PackKind.PHRASE_TABLE)).first())
    }

    @Test
    fun onlyOneSoundPackIsOn() {
        install(soundManifest("a1"), "key.wav" to wave())
        install(soundManifest("a2"), "key.wav" to wave())
        store.setEnabled(PackKind.SOUND, "a1", true)
        store.setEnabled(PackKind.SOUND, "a2", true)
        assertEquals(listOf("a2"), ids(store.enabled(PackKind.SOUND)))
        assertEquals("a2", store.chosenSound())
    }

    @Test
    fun removingForgetsTheStateAndTheFiles() {
        install(phraseManifest())
        store.setEnabled(PackKind.PHRASE_TABLE, "demo", true)
        store.remove(PackKind.PHRASE_TABLE, "demo")
        install(phraseManifest())
        assertEquals(emptyList<String>(), ids(store.enabled(PackKind.PHRASE_TABLE)))
    }

    @Test
    fun theOrderOfTheListIsTheUsers() {
        install(symbolManifest("b"))
        install(symbolManifest("a"))
        install(phraseManifest("z"))
        val before = store.listing().packs.map { it.key }
        assertEquals(listOf("phrase_table/z", "symbol_set/a", "symbol_set/b"), before)
        store.reorder(listOf("symbol_set/b", "phrase_table/z"))
        assertEquals(
            listOf("symbol_set/b", "phrase_table/z", "symbol_set/a"),
            PackStore(root).listing().packs.map { it.key }
        )
        assertEquals(listOf("b", "a"), ids(store.installed(PackKind.SYMBOL_SET)))
    }

    @Test
    fun whatCannotBeReadOrUsedIsCountedNotListed() {
        install(phraseManifest())
        File(root, "phrase_table/broken").pack("kind = ")
        File(root, "phrase_table/renamed").pack(phraseManifest("other"))
        File(root, "music/m").pack(manifest("music", "m", ""))
        val listing = store.listing()
        assertEquals(listOf("demo"), ids(listing.packs))
        assertEquals(1, listing.unused)
        assertEquals(listOf("broken", "renamed"), listing.unreadable.map { it.id })
    }

    @Test
    fun aDamagedStateFileIsSetAsideNotOverwritten() {
        install(phraseManifest())
        store.setEnabled(PackKind.PHRASE_TABLE, "demo", true)
        File(root, "state.json").writeText("{")
        assertEquals(emptyList<String>(), ids(store.enabled(PackKind.PHRASE_TABLE)))
        store.setEnabled(PackKind.PHRASE_TABLE, "demo", true)
        assertEquals("{", File(root, "state.json.damaged").readText())
    }

    @Test
    fun aStateFileNestedPastTheBoundIsSetAsideNotParsed() {
        install(phraseManifest())
        val deep = "{\"enabled\":" + "[".repeat(100_000)
        File(root, "state.json").writeText(deep)
        assertEquals(emptyList<String>(), ids(store.enabled(PackKind.PHRASE_TABLE)))
        store.setEnabled(PackKind.PHRASE_TABLE, "demo", true)
        assertEquals(deep, File(root, "state.json.damaged").readText())
    }

    private fun stateCannotBeWritten() {
        File(root, "state.json.tmp").mkdirs()
    }

    private fun phrases(id: String = "demo") =
        (store.installed(PackKind.PHRASE_TABLE).single { it.id == id }.content as PackContent.PhraseList)
            .phrases.map { it.text }

    @Test
    fun aPackCanStillBeDeletedWhenTheStateCannotBeWritten() {
        install(phraseManifest())
        stateCannotBeWritten()

        assertThrows(IOException::class.java) { store.setEnabled(PackKind.PHRASE_TABLE, "demo", true) }
        assertThrows(IOException::class.java) { store.remove(PackKind.PHRASE_TABLE, "demo") }

        assertFalse(store.directory(PackKind.PHRASE_TABLE, "demo").exists())
    }

    @Test
    fun aReplacementWhoseStateCannotBeWrittenKeepsTheOldPack() {
        install(phraseManifest(text = "旧的"))
        File(root, "state.json").delete()
        val staged = store.stage(archive(phraseManifest(text = "新的")), "a.zip")
        stateCannotBeWritten()

        assertThrows(IOException::class.java) { staged.commit() }

        assertEquals(listOf("旧的"), phrases())
    }

    @Test
    fun anOldPackThatCannotBeMovedBackIsKeptForTheNextTime() {
        install(phraseManifest(text = "旧的"))
        val kept = File(root, "phrase_table/.replaced-demo")
        assertTrue(store.directory(PackKind.PHRASE_TABLE, "demo").renameTo(kept))

        PackStore(root) { _, _ -> false }.listing()

        assertTrue(File(kept, "plugin.toml").isFile)
        assertEquals(listOf("旧的"), phrases())
    }

    @Test
    fun aReplacementThatCanBeNeitherRecordedNorMovedAsideStillKeepsTheOldPack() {
        install(phraseManifest(text = "旧的"))
        File(root, "state.json").delete()
        val stuck = PackStore(root) { from, to -> to.parentFile?.name != ".incoming" && from.renameTo(to) }
        val staged = stuck.stage(archive(phraseManifest(text = "新的")), "a.zip")
        stateCannotBeWritten()

        assertThrows(IOException::class.java) { staged.commit() }

        assertEquals(listOf("旧的"), phrases())
    }

    @Test
    fun aPackThatCanNoLongerBeReadDoesNotTakeOneOfTheSixteenPlaces() {
        for (at in 0..16) install(phraseManifest("p$at"))
        for (at in 0 until 16) assertTrue(store.setEnabled(PackKind.PHRASE_TABLE, "p$at", true))
        assertFalse(store.setEnabled(PackKind.PHRASE_TABLE, "p16", true))
        File(store.directory(PackKind.PHRASE_TABLE, "p0"), "plugin.toml").writeText("kind = ")

        assertTrue(store.setEnabled(PackKind.PHRASE_TABLE, "p16", true))
    }
}

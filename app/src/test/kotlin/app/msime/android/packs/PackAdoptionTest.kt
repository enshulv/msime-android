package app.msime.android.packs

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PackAdoptionTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val root by lazy { File(folder.root, "packs") }
    private val old by lazy { File(folder.root, "plugins") }
    private val store by lazy { PackStore(root) }

    private fun oldPack(path: String, manifest: String, vararg files: Pair<String, ByteArray>) {
        File(old, path).pack(manifest, *files)
    }

    private fun released() {
        oldPack("phrase_table/b", phraseManifest("b"))
        oldPack("phrase_table/a", phraseManifest("a"))
        oldPack("phrase_table/off", phraseManifest("off"))
        oldPack("command_table/sig", commandManifest())
        oldPack("symbol_set/arrows", symbolManifest())
        oldPack("sound/tap", soundManifest(), "key.wav" to wave())
        oldPack(
            "helpcode/custom-h",
            manifest("helpcode", "custom-h", "[helpcode]\ntable = \"t.txt\""),
            "t.txt" to "阿=ek".toByteArray()
        )
        oldPack("music/song", manifest("music", "song", ""), "a.wav" to wave())
        oldPack("effect/glow", manifest("effect", "glow", ""))
        oldPack("sound/tune", manifest("sound", "tune", "mode = \"sequence\""))
        oldPack("phrase_table/bad", "kind = ")
        File(old, "phrase_table/.staging-x").pack(phraseManifest("x"))
        File(old, "packs.lock").writeText("")
        File(old, "mentions.json").writeText("{}")
    }

    private val choice = LegacyChoice(
        enabled = mapOf(
            PackKind.PHRASE_TABLE to listOf("b", "gone", "a"),
            PackKind.COMMAND_TABLE to listOf("sig"),
            PackKind.SOUND to listOf("tap")
        ),
        order = listOf("symbol_set/arrows", "phrase_table/a", "phrase_table/gone")
    )

    private fun ids(kind: PackKind) = store.enabled(kind).map { it.id }

    @Test
    fun everyPackComesOverWithItsSwitchesAndOrder() {
        released()
        store.adopt(old, choice)
        val listing = store.listing()
        assertEquals(7, listing.packs.size)
        assertEquals(3, listing.unused)
        assertEquals(1, listing.unreadable.size)
        assertEquals(listOf("b", "a"), ids(PackKind.PHRASE_TABLE))
        assertEquals(listOf("sig"), ids(PackKind.COMMAND_TABLE))
        assertEquals(listOf("arrows"), ids(PackKind.SYMBOL_SET))
        assertEquals("tap", store.chosenSound())
        assertEquals(listOf("symbol_set/arrows", "phrase_table/a"), listing.packs.take(2).map { it.key })
        assertTrue(File(old, "phrase_table/a/plugin.toml").isFile)
        assertTrue(File(root, "music/song/a.wav").isFile)
        assertFalse(File(root, "phrase_table/.staging-x").exists())
    }

    @Test
    fun runningAgainChangesNothingTheUserDid() {
        released()
        store.adopt(old, choice)
        store.setEnabled(PackKind.PHRASE_TABLE, "a", false)
        store.setEnabled(PackKind.PHRASE_TABLE, "off", true)
        store.remove(PackKind.SYMBOL_SET, "arrows")
        store.adopt(old, choice)
        assertEquals(listOf("b", "off"), ids(PackKind.PHRASE_TABLE))
        assertEquals(emptyList<String>(), store.installed(PackKind.SYMBOL_SET).map { it.id })
    }

    @Test
    fun aPackInstalledHereBeforeTheMoveKeepsItsOwnContent() {
        released()
        val mine = folder.newFile().writeZip(listOf(item("plugin.toml", phraseManifest("a", "新版的"))))
        store.stage(mine, "a.zip").commit()
        store.adopt(old, choice)
        val a = store.installed(PackKind.PHRASE_TABLE).first { it.id == "a" }
        assertEquals("新版的", (a.content as PackContent.PhraseList).phrases.single().text)
        assertEquals(listOf("b"), ids(PackKind.PHRASE_TABLE))
    }

    @Test
    fun aMoveCutOffHalfwayFinishesWithoutDuplicates() {
        released()
        File(root, "phrase_table/a").pack(phraseManifest("a"))
        File(root, ".incoming/zz").pack(phraseManifest("b"))
        store.adopt(old, choice)
        assertEquals(listOf("b", "a"), ids(PackKind.PHRASE_TABLE))
        assertEquals(7, store.listing().packs.size)
        assertEquals(1, store.listing().unreadable.size)
    }

    @Test
    fun aBuiltInSoundChoiceIsKept() {
        oldPack("phrase_table/a", phraseManifest("a"))
        store.adopt(old, LegacyChoice(mapOf(PackKind.SOUND to listOf("msime-bubble")), emptyList()))
        assertEquals("msime-bubble", store.chosenSound())
    }
}

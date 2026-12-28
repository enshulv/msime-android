package app.msime.android.upgrade

import app.msime.android.packs.PackKind
import app.msime.android.packs.PackStore
import app.msime.android.packs.commandManifest
import app.msime.android.packs.manifest
import app.msime.android.packs.phraseManifest
import app.msime.android.packs.soundManifest
import app.msime.android.packs.symbolManifest
import app.msime.android.packs.wave
import app.msime.android.settings.SettingKeys
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LegacyPacksTest {
    private val old = LegacyFixture()
    private val store by lazy { PackStore.at(old.files) }

    @After
    fun tearDown() = old.delete()

    private fun installed(path: String, manifest: String, vararg files: Pair<String, ByteArray>) {
        old.write("plugins/$path/plugin.toml", manifest)
        for ((name, content) in files) File(old.files, "bootstrap/state/plugins/$path/$name").writeBytes(content)
    }

    private fun helpcode(id: String) = installed(
        "helpcode/$id",
        manifest("helpcode", id, "[helpcode]\ntable = \"table.txt\""),
        "table.txt" to "阿=ek\n".toByteArray()
    )

    private fun enabled(kind: PackKind) = store.enabled(kind).map { it.id }

    private fun snapshot() = File(old.files, "bootstrap/state").walk().filter { it.isFile }
        .associate { it.path to it.readText() }

    private fun moveOver() {
        val before = snapshot()
        old.run()
        assertEquals(before, snapshot())
        old.run()
    }

    @Test
    fun aPhoneFromTheFirstPacksReleaseBringsItsCodeTables() {
        helpcode("custom-ab")
        old.preferences("""{"plugins":{"helpcode_pack_quanpin":"custom-ab"}}""")
        moveOver()
        assertEquals(listOf("custom-ab"), store.installed(PackKind.HELPCODE).map { it.id })
        assertEquals(1, store.listing().packs.size)
        assertTrue(old.upgrade().failures().isEmpty())
    }

    @Test
    fun aPhoneWithThePluginsPageBringsEveryPackAndItsSwitches() {
        installed("phrase_table/my-b", phraseManifest("my-b"))
        installed("phrase_table/my-a", phraseManifest("my-a"))
        installed("phrase_table/my-off", phraseManifest("my-off"))
        installed("command_table/sig", commandManifest())
        installed("symbol_set/arrows", symbolManifest())
        installed("sound/tap", soundManifest(), "key.wav" to wave())
        installed(
            "wordbook/cet",
            manifest("wordbook", "cet", "[wordbook]\nfile = \"words.tsv\""),
            "words.tsv" to "a\t甲\n".toByteArray()
        )
        installed("music/song", manifest("music", "song", ""))
        old.preferences(
            """{"plugins":{"phrase_tables":["my-a","my-b"],"command_tables":["sig"],"key_sound":{"pack":"tap"}}}"""
        )
        moveOver()
        val listing = store.listing()
        assertEquals(7, listing.packs.size)
        assertEquals(1, listing.unused)
        assertEquals(listOf("my-a", "my-b"), enabled(PackKind.PHRASE_TABLE))
        assertEquals(listOf("sig"), enabled(PackKind.COMMAND_TABLE))
        assertEquals(listOf("arrows"), enabled(PackKind.SYMBOL_SET))
        assertEquals("tap", store.chosenSound())
        assertTrue(old.upgrade().unsupported().none { it.startsWith("plugins:") || it.startsWith("other_files:") })
    }

    @Test
    fun theNewestReleaseKeepsItsListOrder() {
        installed("phrase_table/my-a", phraseManifest("my-a"))
        installed("symbol_set/arrows", symbolManifest())
        installed("effect/glow", manifest("effect", "glow", ""))
        old.write("plugins/mentions.json", """{"format_version":1,"entries":[]}""")
        old.write("plugins/packs.lock", "")
        old.preferences(
            """{"plugins":{"plugin_order":["symbol_set/arrows","phrase_table/my-a"],"phrase_tables":[]}}"""
        )
        moveOver()
        assertEquals(listOf("symbol_set/arrows", "phrase_table/my-a"), store.listing().packs.map { it.key })
        assertEquals(emptyList<String>(), enabled(PackKind.PHRASE_TABLE))
        assertEquals("default", store.chosenSound())
    }

    @Test
    fun theKeySoundAndItsVolumeComeOverWithoutAPacksFolder() {
        old.preferences("""{"plugins":{"key_sound":{"volume":30}}}""")
        moveOver()
        assertEquals("default", store.chosenSound())
        assertEquals(30, old.settings.all[SettingKeys.AndroidSoundVolume.STORAGE])
    }

    @Test
    fun aReleasedPhoneWithoutAPacksFolderKeepsTheClickyKeyboardSound() {
        old.preferences("{}")
        moveOver()
        assertEquals(0, store.listing().packs.size)
        assertEquals("default", store.chosenSound())
        assertEquals(100, old.settings.all[SettingKeys.AndroidSoundVolume.STORAGE])
        assertTrue(old.upgrade().failures().isEmpty())
    }

    @Test
    fun aFreshInstallStoresNothing() {
        old.run()

        assertNull(store.chosenSound())
        assertFalse(File(old.files, "packs").exists())
    }

    @Test
    fun aSoundAlreadyChosenHereIsNotReplaced() {
        assertTrue(store.setEnabled(PackKind.SOUND, "msime-bubble", true))
        old.preferences("{}")

        moveOver()

        assertEquals("msime-bubble", store.chosenSound())
    }

    @Test
    fun theSystemSoundChosenHereStaysChosen() {
        assertTrue(store.setEnabled(PackKind.SOUND, "msime-bubble", true))
        assertTrue(store.setEnabled(PackKind.SOUND, "msime-bubble", false))
        old.preferences("{}")

        moveOver()

        assertNull(store.chosenSound())
    }

    private fun twoTables() {
        installed("phrase_table/my-a", phraseManifest("my-a"))
        installed("phrase_table/my-off", phraseManifest("my-off"))
        installed("command_table/sig", commandManifest())
    }

    private fun turnedOn() = old.preferences("""{"plugins":{"phrase_tables":["my-a"],"command_tables":["sig"]}}""")

    private fun said() = old.upgrade().unsupported().filter {
        it.startsWith("phrase_") || it.startsWith("packs_")
    }.toSet()

    @Test
    fun withSettingsThatCannotBeReadTheTablesComeOverSwitchedOffAndStayOff() {
        twoTables()
        installed("symbol_set/arrows", symbolManifest())
        old.write("preferences.json", "")

        old.run()

        assertEquals(2, store.installed(PackKind.PHRASE_TABLE).size)
        assertEquals(emptyList<String>(), enabled(PackKind.PHRASE_TABLE))
        assertEquals(emptyList<String>(), enabled(PackKind.COMMAND_TABLE))
        assertEquals(emptyList<String>(), enabled(PackKind.SYMBOL_SET))
        assertNull(store.chosenSound())
        assertEquals(setOf("packs_off:4"), said())

        turnedOn()
        old.run()
        old.upgrade().retry()
        old.run()

        assertEquals(emptyList<String>(), enabled(PackKind.PHRASE_TABLE))
    }

    private fun upgradedByADevelopmentBuild(vararg listed: String, unsorted: Boolean = false) {
        val editor = old.state.edit().putBoolean("done_PHRASES", true)
            .putStringSet("unsupported", listed.toSet())
        if (unsorted) editor.putBoolean("phrase_tables_unsorted", true)
        editor.commit()
    }

    @Test
    fun tablesADevelopmentBuildMergedIntoThePhrasesArriveSwitchedOff() {
        twoTables()
        turnedOn()
        upgradedByADevelopmentBuild("disabled_phrases:1", "phrase_positions:1")

        old.run()

        assertEquals(2, store.installed(PackKind.PHRASE_TABLE).size)
        assertEquals(emptyList<String>(), enabled(PackKind.PHRASE_TABLE))
        assertEquals(listOf("sig"), enabled(PackKind.COMMAND_TABLE))
        assertEquals(setOf("phrase_tables_merged:1"), said())
        assertTrue(old.upgrade().unsupported().none { it.startsWith("disabled_phrases") })
    }

    @Test
    fun tablesADevelopmentBuildCouldNotSortAreSaidToBeOffNotMerged() {
        twoTables()
        turnedOn()
        upgradedByADevelopmentBuild("disabled_phrases:2", unsorted = true)

        old.run()

        assertEquals(emptyList<String>(), enabled(PackKind.PHRASE_TABLE))
        assertEquals(setOf("packs_off:3"), said())
        assertTrue(old.upgrade().unsupported().none { it.startsWith("disabled_phrases") })
    }

    @Test
    fun aDevelopmentBuildThatHadNoTableOnLeavesNothingToSay() {
        twoTables()
        old.preferences("{}")
        upgradedByADevelopmentBuild()

        old.run()

        assertEquals(emptySet<String>(), said())
    }

    private fun here(path: String, manifest: String, vararg files: Pair<String, String>) {
        val directory = File(old.files, "packs/$path").apply { mkdirs() }
        File(directory, "plugin.toml").writeText(manifest)
        for ((name, content) in files) File(directory, name).writeText(content)
    }

    private fun keptOut(upgrade: LegacyUpgrade) =
        upgrade.unsupported().filterTo(HashSet()) { it.startsWith("packs_kept_out") }

    @Test
    fun aPackThisAppAlreadyHoldsDifferentlyIsSaidToStayBehind() {
        installed("phrase_table/my-a", phraseManifest("my-a"))
        installed("symbol_set/arrows", symbolManifest())
        here("phrase_table/my-a", phraseManifest("my-a") + "\n# changed here\n")
        here("symbol_set/arrows", symbolManifest())

        val upgrade = old.run()

        assertEquals(setOf("packs_kept_out:1"), keptOut(upgrade))
        assertFalse(anyNotYetBroughtOver(listOf("packs_kept_out:1")))
    }

    @Test
    fun aPackRemovedHereIsSaidToStayBehind() {
        installed("phrase_table/my-a", phraseManifest("my-a"))
        store.remove(PackKind.PHRASE_TABLE, "my-a")

        val upgrade = old.run()

        assertEquals(setOf("packs_kept_out:1"), keptOut(upgrade))
    }

    @Test
    fun givingUpOnPacksSaysHowManyStayBehind() {
        installed("phrase_table/my-a", phraseManifest("my-a"))
        File(old.files, "packs").writeText("x")
        val upgrade = old.run()
        assertTrue(Category.PACKS in upgrade.failures())

        upgrade.forsake(Category.PACKS)

        assertEquals(setOf("packs_kept_out:1"), keptOut(upgrade))
    }

    @Test
    fun anAuxiliaryCodeTableHeldNowhereHereIsSaidToStayBehind() {
        val toml = manifest("helpcode", "custom-ab", "[helpcode]\ntable = \"table.txt\"")
        helpcode("custom-ab")
        here("helpcode/custom-ab", toml, "table.txt" to "阿=xx\n")
        File(old.files, "helpcode/custom").mkdirs()
        File(old.files, "helpcode/custom/custom-ab.txt").writeText("阿=yy\n")
        helpcode("custom-cd")
        here("helpcode/custom-cd", manifest("helpcode", "custom-cd", "[helpcode]\ntable = \"table.txt\""))

        val upgrade = old.run()

        assertEquals(setOf("packs_kept_out:1"), keptOut(upgrade))
    }

    @Test
    fun hiddenFilesAndEmptyFoldersDoNotMakeAPackDifferent() {
        installed("phrase_table/my-a", phraseManifest("my-a"), ".DS_Store" to "x".toByteArray())
        File(old.files, "bootstrap/state/plugins/phrase_table/my-a/empty").mkdirs()
        here("phrase_table/my-a", phraseManifest("my-a"), ".nomedia" to "")
        File(old.files, "bootstrap/state/plugins/phrase_table/my-b").mkdirs()
        here("phrase_table/my-b", phraseManifest("my-b"))

        val upgrade = old.run()

        assertEquals(emptySet<String>(), keptOut(upgrade))
    }
}

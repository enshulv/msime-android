package app.msime.android.upgrade

import app.msime.android.home.PackHelpcode
import app.msime.android.packs.PackKind
import app.msime.android.packs.PackStore
import app.msime.android.packs.manifest
import app.msime.android.settings.CustomSchemeChoice
import app.msime.android.settings.HelpcodeUse
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private const val TABLE = "阿=ek\n啊=kk\n"
private const val SETTLED = "helpcode_copies_settled"

@RunWith(RobolectricTestRunner::class)
class LegacyHelpcodePacksTest {
    private val context = RuntimeEnvironment.getApplication()
    private val old = LegacyFixture()
    private val store by lazy { PackStore.at(old.files) }

    @After
    fun tearDown() = old.delete()

    private fun pack(id: String, table: String = TABLE) {
        old.write("plugins/helpcode/$id/plugin.toml", manifest("helpcode", id, "[helpcode]\ntable = \"table.txt\""))
        old.write("plugins/helpcode/$id/table.txt", table)
    }

    private fun copy(id: String) = File(old.files, "helpcode/custom/$id.txt")

    private fun own(id: String, table: String) {
        copy(id).parentFile!!.mkdirs()
        copy(id).writeText(table)
    }

    private fun installed() = store.installed(PackKind.HELPCODE)

    private fun chosen(use: String, id: String) = old.preferences("""{"plugins":{"helpcode_pack_$use":"$id"}}""")

    private fun schema(key: String) = old.settings.all[key]

    @Test
    fun theChosenPackWithABadLineStaysChosenAndUsable() {
        pack("custom-ab", "阿=ek\n写坏的一行\n啊=kk\n")
        chosen("quanpin", "custom-ab")

        old.run()

        assertEquals("custom/custom-ab", schema(SettingKeys.HelpcodeQuanpinHelpcodeSchema.STORAGE))
        assertEquals("阿=ek\n写坏的一行\n啊=kk\n", copy("custom-ab").readText())
        assertEquals(listOf("custom-ab"), installed().map { it.id })
        assertTrue(store.listing().unreadable.isEmpty())
    }

    @Test
    fun theTableChosenForShuangpinStaysChosenToo() {
        pack("custom-ab")
        pack("custom-cd")
        chosen("shuangpin", "custom-cd")

        old.run()
        launch()

        assertEquals("custom/custom-cd", schema(SettingKeys.HelpcodeShuangpinHelpcodeSchema.STORAGE))
        assertEquals(TABLE, copy("custom-cd").readText())
        assertFalse(copy("custom-ab").exists())
    }

    @Test
    fun aPackNobodyChoseIsStoredOnceAndCanStillBePicked() {
        pack("custom-ab", "阿=ek\n坏\n")

        old.run()
        launch()

        assertFalse(copy("custom-ab").exists())
        val helpcode = PackHelpcode(old.files, CustomSchemeChoice(SettingsStore(context)))
        assertTrue(helpcode.use(installed().single(), HelpcodeUse.QUANPIN))
        assertEquals("阿=ek\n坏\n", copy("custom-ab").readText())
    }

    @Test
    fun aLooseTableOfTheSameNameIsNotOverwrittenByTheChosenPack() {
        pack("custom-ab")
        old.write("helpcodes/custom/custom-ab.txt", "阿=zz\n")
        chosen("quanpin", "custom-ab")

        old.run()

        assertEquals("阿=zz\n", copy("custom-ab").readText())
    }

    @Test
    fun aPackWhoseManifestCannotBeReadStillBringsItsTableWhenNobodyChoseIt() {
        old.write("plugins/helpcode/custom-ab/plugin.toml", "schema_version = 1\n[helpcode]\ntable = 'table.txt'\n")
        old.write("plugins/helpcode/custom-ab/table.txt", TABLE)

        old.run()
        launch()

        assertEquals(TABLE, copy("custom-ab").readText())
    }

    @Test
    fun everyTableIsKeptWhileTheOldPreferencesCannotBeRead() {
        pack("custom-ab")
        old.write("preferences.json", "{")

        old.run()
        launch()

        assertEquals(TABLE, copy("custom-ab").readText())
    }

    private fun alreadyHere(id: String, table: String) {
        val directory = File(old.files, "packs/helpcode/$id").apply { mkdirs() }
        File(directory, "plugin.toml")
            .writeText(manifest("helpcode", id, "[helpcode]\ntable = \"table.txt\""))
        File(directory, "table.txt").writeText(table)
    }

    @Test
    fun aPackWhoseNameIsAlreadyTakenHereStillBringsItsTable() {
        pack("custom-ab")
        alreadyHere("custom-ab", "阿=zz\n")

        old.run()

        assertEquals(TABLE, copy("custom-ab").readText())
    }

    @Test
    fun aPackRemovedHereBeforeTheUpgradeStillBringsItsTable() {
        pack("custom-ab")
        alreadyHere("custom-ab", "阿=zz\n")
        assertTrue(store.remove(PackKind.HELPCODE, "custom-ab"))

        old.run()

        assertEquals(TABLE, copy("custom-ab").readText())
    }

    @Test
    fun aPackThatCouldNotBeStoredStillBringsItsTable() {
        pack("custom-ab")
        File(old.files, "packs").mkdirs()
        File(old.files, "packs/helpcode").writeText("")

        old.run()

        assertEquals(TABLE, copy("custom-ab").readText())
    }

    @Test
    fun aTableThePacksStepCouldNotStoreOutlivesGivingUpOnIt() {
        pack("custom-ab")
        File(old.files, "packs").mkdirs()
        File(old.files, "packs/helpcode").writeText("")

        old.run()
        old.upgrade().forsake(Category.PACKS)
        launch()

        assertEquals(TABLE, copy("custom-ab").readText())
    }

    private fun launch() = UpgradeRunner.start(context, old.upgrade(), spawn = { error("no thread") })

    private fun choose(id: String) =
        old.settings.edit().putString(SettingKeys.HelpcodeQuanpinHelpcodeSchema.STORAGE, "custom/$id").commit()

    @Test
    fun theSpareCopiesGoAndTheOnesInUseStay() {
        for (id in listOf("spare", "quanpin", "shuangpin", "edited", "loose")) pack(id)
        old.write("helpcodes/custom/loose.txt", TABLE)
        old.run()
        own("edited", "阿=zz\n")
        choose("quanpin")
        old.settings.edit()
            .putString(SettingKeys.HelpcodeShuangpinHelpcodeSchema.STORAGE, "custom/shuangpin")
            .commit()

        launch()

        assertFalse(copy("spare").exists())
        assertEquals(TABLE, copy("quanpin").readText())
        assertEquals(TABLE, copy("shuangpin").readText())
        assertEquals("阿=zz\n", copy("edited").readText())
        assertEquals(TABLE, copy("loose").readText())
        assertEquals(5, installed().size)
    }

    @Test
    fun theSpareCopiesAreClearedOnlyOnce() {
        pack("spare")
        old.run()
        launch()
        assertFalse(copy("spare").exists())
        own("spare", TABLE)

        launch()

        assertTrue(copy("spare").exists())
    }

    @Test
    fun theCopiesWaitUntilThePacksHaveArrived() {
        pack("spare")
        old.run()
        old.state.edit().remove("done_${Category.PACKS.name}").commit()

        launch()
        assertTrue(copy("spare").exists())

        old.state.edit().putBoolean("done_${Category.PACKS.name}", true).commit()
        launch()
        assertFalse(copy("spare").exists())
    }

    @Test
    fun theCopiesWaitUntilTheSettingsHaveArrived() {
        pack("spare")
        old.run()
        old.state.edit().remove("done_${Category.SETTINGS.name}").commit()

        launch()
        assertTrue(copy("spare").exists())

        old.state.edit().putBoolean("done_${Category.SETTINGS.name}", true).commit()
        launch()
        assertFalse(copy("spare").exists())
    }

    @Test
    fun theTableTheOldAppHadChosenIsNeverCleared() {
        pack("custom-ab")
        chosen("quanpin", "custom-ab")
        old.run()
        choose("ziranma")
        old.state.edit().remove(SETTLED).commit()

        launch()

        assertEquals(TABLE, copy("custom-ab").readText())
    }

    @Test
    fun nothingIsClearedOnceTheOldPreferencesStopBeingReadable() {
        pack("spare")
        old.run()
        old.write("preferences.json", "{")

        launch()

        assertTrue(copy("spare").exists())
    }
}

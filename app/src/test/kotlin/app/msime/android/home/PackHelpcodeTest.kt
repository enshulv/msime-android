package app.msime.android.home

import app.msime.android.packs.PackKind
import app.msime.android.packs.PackStore
import app.msime.android.packs.manifest
import app.msime.android.settings.CustomSchemeChoice
import app.msime.android.settings.HelpcodeUse
import app.msime.android.settings.SettingsStore
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh")
class PackHelpcodeTest {
    private val context = RuntimeEnvironment.getApplication()
    private val filesDir: File get() = context.filesDir
    private val choice get() = CustomSchemeChoice(SettingsStore(context))
    private val copy get() = File(filesDir, "helpcode/custom/demo.txt")

    private fun install(table: String) {
        val directory = File(filesDir, "packs/helpcode/demo").apply { mkdirs() }
        File(directory, "plugin.toml")
            .writeText(manifest("helpcode", "demo", "[helpcode]\ntable = \"table.txt\""))
        File(directory, "table.txt").writeText(table)
    }

    private fun pack() = PackStore.at(filesDir).installed(PackKind.HELPCODE).single()

    private fun helpcode() = PackHelpcode(filesDir, choice)

    private fun own(table: String) {
        copy.parentFile!!.mkdirs()
        copy.writeText(table)
    }

    @Test
    fun usingATableSelectsItForThatSchemeOnly() {
        install("好=hz\n")
        val before = choice.table(HelpcodeUse.SHUANGPIN)

        assertTrue(helpcode().use(pack(), HelpcodeUse.QUANPIN))

        assertEquals("好=hz\n", copy.readText())
        assertEquals("custom/demo", choice.table(HelpcodeUse.QUANPIN))
        assertEquals(before, choice.table(HelpcodeUse.SHUANGPIN))
        assertEquals(listOf(HelpcodeUse.QUANPIN), helpcode().inUse(pack()))
    }

    @Test
    fun aTableTheUserImportedUnderTheSameNameIsAConflictAndSurvivesDeletingThePack() {
        install("好=hz\n")
        own("好=ab\n")
        choice.useTable(HelpcodeUse.QUANPIN, "custom/demo")

        assertTrue(helpcode().conflicts(pack()))
        assertEquals(emptyList<HelpcodeUse>(), helpcode().inUse(pack()))

        helpcode().withdraw("demo", helpcode().table(pack()))

        assertEquals("好=ab\n", copy.readText())
        assertEquals("custom/demo", choice.table(HelpcodeUse.QUANPIN))
    }

    @Test
    fun deletingThePackTakesItsCopyAndSelectionAway() {
        install("好=hz\n")
        helpcode().use(pack(), HelpcodeUse.SHUANGPIN)
        assertFalse(helpcode().conflicts(pack()))

        helpcode().withdraw("demo", helpcode().table(pack()))

        assertFalse(copy.exists())
        assertEquals(CustomSchemeChoice.FALLBACK_TABLE, choice.table(HelpcodeUse.SHUANGPIN))
    }

    @Test
    fun replacingThePackRefreshesItsCopyButNotTheUsersOwn() {
        install("好=hz\n")
        helpcode().use(pack(), HelpcodeUse.QUANPIN)
        val old = helpcode().table(pack())
        install("好=nz\n")

        helpcode().refresh(pack(), old)

        assertEquals("好=nz\n", copy.readText())

        own("好=ab\n")
        helpcode().refresh(pack(), old)

        assertEquals("好=ab\n", copy.readText())
    }

    @Test
    fun thePageSaysHowManyLinesOfATableWereSkipped() {
        install("好=hz\n写坏的一行\n又一行\n")
        val activity = Robolectric.buildActivity(PacksActivity::class.java).setup().get()

        assertTrue(activity.screen().toString(), "辅助码表 · 跳过 2 行" in activity.screen())
    }

    @Test
    fun thePageOffersBothSchemesAndSaysWhichUsesTheTable() {
        install("好=hz\n")
        val activity = Robolectric.buildActivity(PacksActivity::class.java).setup().get()
        activity.tap("示例包")
        val list = requireNotNull(dialog()).listView
        val at = (0 until list.adapter.count).first { list.adapter.getItem(it).toString() == "用作全拼辅助码" }

        list.performItemClick(list, at, at.toLong())

        assertTrue(activity.screen().toString(), "辅助码表 · 全拼在用" in activity.screen())
        assertEquals("custom/demo", choice.table(HelpcodeUse.QUANPIN))
    }
}

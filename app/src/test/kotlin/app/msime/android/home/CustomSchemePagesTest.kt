package app.msime.android.home

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import app.msime.android.data.custom.Import
import app.msime.android.data.custom.ImportProblem
import app.msime.android.data.custom.LayoutErrorCode
import app.msime.android.data.custom.builtinShuangpinLayout
import app.msime.android.data.custom.shuangpinLayouts
import app.msime.android.settings.CustomSchemeChoice
import app.msime.android.settings.HelpcodeUse
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CustomSchemePagesTest {
    private val filesDir: File get() = RuntimeEnvironment.getApplication().filesDir

    private fun texts(view: View): List<String> = when (view) {
        is TextView -> listOf(view.text.toString())
        is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    private inline fun <reified A : android.app.Activity> shown(): List<String> {
        val activity = Robolectric.buildActivity(A::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        return texts(activity.findViewById(android.R.id.content))
    }

    @Test
    fun theEngineChecksWhatIsImportedAndNamesTheLine() {
        val library = shuangpinLayouts(filesDir)
        val broken = "name = \"x\"\nbroken\n"
        assertEquals(
            Import.Rejected(listOf(ImportProblem.Layout(LayoutErrorCode.SYNTAX, listOf("2")))),
            library.import("bad.toml", broken.byteInputStream(), false)
        )
        val template = builtinShuangpinLayout(1)
        assertEquals(Import.Saved("mine"), library.import("mine.toml", template.byteInputStream(), false))
        assertEquals(emptyList<ImportProblem>(), library.list().single().errors)
    }

    @Test
    fun theLayoutPageListsCustomLayoutsAndMarksBrokenOnes() {
        val directory = File(filesDir, "shuangpin/custom").apply { mkdirs() }
        val named = builtinShuangpinLayout(0).replace(Regex("name = \".*\""), "name = \"甲\"")
        File(directory, "good.toml").writeText(named)
        File(directory, "bad.toml").writeText("broken\n")
        val texts = shown<ShuangpinLayoutsActivity>()
        assertTrue(texts.toString(), "甲" in texts)
        assertTrue(texts.toString(), "bad" in texts)
    }

    @Test
    fun theTablePageListsAnImportedTableByItsName() {
        val directory = File(filesDir, "helpcode/custom").apply { mkdirs() }
        File(directory, "mine.txt").writeText("# name: 我的码表\n阿=ek\n")
        assertTrue("我的码表" in shown<HelpcodeTablesActivity>())
    }

    private fun tablePageFor(schema: String): Pair<List<String>, List<String>> {
        val context = RuntimeEnvironment.getApplication()
        val store = SettingsStore(context)
        CustomSchemeChoice(store).useTable(HelpcodeUse.QUANPIN, schema)
        val activity = Robolectric.buildActivity(HelpcodeTablesActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val page = texts(activity.findViewById(android.R.id.content))
        val label = activity.getString(R.string.custom_table_quanpin)
        views(activity.findViewById(android.R.id.content)).first { view ->
            view.hasOnClickListeners() && label in texts(view)
        }.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val dialog = ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        val list = dialog.listView.adapter
        val choices = (0 until list.count).map { list.getItem(it).toString() }
        assertEquals(schema, CustomSchemeChoice(store).table(HelpcodeUse.QUANPIN))
        return page to choices
    }

    private fun views(view: View): List<View> = listOf(view) +
        (
            (view as? ViewGroup)?.let { group -> (0 until group.childCount).flatMap { views(group.getChildAt(it)) } }
                ?: emptyList()
            )

    @Test
    fun aTableNoLongerShippedIsNamedAsSuchAndNotOffered() {
        val names = RuntimeEnvironment.getApplication().resources.getStringArray(R.array.custom_withdrawn_tables)
        for ((schema, name) in CustomSchemeChoice.WITHDRAWN_TABLES.zip(names)) {
            val (page, choices) = tablePageFor(schema)
            val row = page.single { "不再随应用提供" in it }
            assertTrue(row, name in row && "$schema.txt" in row)
            assertEquals(listOf("自然码", "小鹤", "蓝天小雨点", "首右 2.0"), choices)
        }
    }

    @Test
    fun anImportedTableWithTheSameNameIsShownAsTheOneInUse() {
        val directory = File(filesDir, "helpcode/custom").apply { mkdirs() }
        File(directory, "jiajia.txt").writeText("# name: 我的码表\n阿=ek\n")
        val (page, choices) = tablePageFor("jiajia")
        assertEquals(emptyList<String>(), page.filter { "不再随应用提供" in it })
        assertEquals(2, page.count { it == "我的码表" })
        assertEquals(listOf("自然码", "小鹤", "蓝天小雨点", "首右 2.0", "我的码表"), choices)
    }

    @Test
    fun everyOfferedTableShipsWithTheAppAndTheWithdrawnOnesDoNot() {
        val offered = SettingKeys.HelpcodeQuanpinHelpcodeSchema.VALUES - CustomSchemeChoice.WITHDRAWN_TABLES.toSet()
        val shipped = File("src/main/assets/helpcode").listFiles().orEmpty()
            .filter { it.extension == "txt" }
            .map { it.nameWithoutExtension }
        assertEquals(offered.toSet(), shipped.toSet())
    }
}

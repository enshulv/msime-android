package app.msime.android.home

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.data.custom.Import
import app.msime.android.data.custom.ImportProblem
import app.msime.android.data.custom.LayoutErrorCode
import app.msime.android.data.custom.builtinShuangpinLayout
import app.msime.android.data.custom.shuangpinLayouts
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
}

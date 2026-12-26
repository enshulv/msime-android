package app.msime.android.data.custom

import java.io.File
import java.io.IOException
import java.io.InputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LayoutLibraryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val directory by lazy { File(folder.root, "shuangpin/custom") }
    private val checked = mutableListOf<String>()
    private val check = LayoutCheck { id, text ->
        checked += id
        if (text.startsWith("ok")) {
            LayoutReport(text.removePrefix("ok").substringBefore('#').trim(), emptyList())
        } else {
            LayoutReport("", listOf("2\t1"))
        }
    }
    private val refused = ImportProblem.Layout(LayoutErrorCode.SYNTAX, listOf("1"))
    private val library by lazy { LayoutLibrary(CustomFiles(directory, "toml"), check) }

    private fun import(name: String, text: String, replace: Boolean = false) =
        library.import(name, text.byteInputStream(), replace)

    @Test
    fun aValidImportIsStoredByteForByte() {
        val text = "ok 名字 # 注释\r\n"
        assertEquals(Import.Saved("mine"), import("mine.toml", text))
        assertArrayEquals(text.toByteArray(), library.export("mine"))
        assertEquals(listOf("custom/mine"), checked)
    }

    @Test
    fun anInvalidImportStoresNothing() {
        assertEquals(Import.Rejected(listOf(refused)), import("mine.toml", "bad"))
        assertEquals(emptyList<LayoutEntry>(), library.list())
    }

    @Test
    fun anExistingNameAsksBeforeItIsReplaced() {
        import("mine.toml", "ok first")
        assertEquals(Import.Exists("mine"), import("mine.toml", "ok second"))
        assertEquals("ok first", library.text("mine"))
        assertEquals(Import.Saved("mine"), import("mine.toml", "ok second", replace = true))
        assertEquals("ok second", library.text("mine"))
    }

    @Test
    fun aBadFileNeverReplacesAGoodOne() {
        import("mine.toml", "ok first")
        import("mine.toml", "bad", replace = true)
        assertEquals("ok first", library.text("mine"))
    }

    @Test
    fun badNamesOversizeAndUnreadableInputAreRefused() {
        assertEquals(Import.BadName, import(".x.toml", "ok"))
        assertEquals(Import.TooLarge, import("big.toml", "ok" + " ".repeat(64 * 1024)))
        val broken = object : InputStream() {
            override fun read(): Int = throw IOException()
        }
        assertEquals(Import.Unreadable, library.import("x.toml", broken, false))
        val notUtf8 = byteArrayOf(0xC4.toByte(), 0xE3.toByte())
        assertEquals(Import.Unreadable, library.import("x.toml", notUtf8.inputStream(), false))
        assertEquals(emptyList<LayoutEntry>(), library.list())
        assertEquals(emptyList<String>(), checked)
    }

    @Test
    fun savingAnEditOverwritesOnlyWhenItPasses() {
        import("mine.toml", "ok first")
        assertEquals(listOf(refused), library.save("mine", "bad"))
        assertEquals("ok first", library.text("mine"))
        assertEquals(emptyList<String>(), library.save("mine", "ok second"))
        assertEquals("ok second", library.text("mine"))
    }

    @Test
    fun anEditTooLargeToLoadIsNotSaved() {
        assertEquals(listOf(ImportProblem.LayoutTooLarge), library.save("mine", "ok" + "字".repeat(30000)))
        assertNull(library.text("mine"))
    }

    @Test
    fun theListShowsNamesAndMarksWhatNoLongerLoads() {
        import("b.toml", "ok 乙")
        File(directory, "a.toml").writeText("broken")
        File(directory, "c.toml").writeText("ok" + " ".repeat(70000))
        assertEquals(
            listOf(
                LayoutEntry("a", "a", listOf(refused)),
                LayoutEntry("b", "乙", emptyList()),
                LayoutEntry("c", "c", listOf(ImportProblem.LayoutTooLarge))
            ),
            library.list()
        )
    }

    @Test
    fun deletingForgetsTheLayout() {
        import("mine.toml", "ok")
        library.delete("mine")
        assertEquals(emptyList<LayoutEntry>(), library.list())
    }
}

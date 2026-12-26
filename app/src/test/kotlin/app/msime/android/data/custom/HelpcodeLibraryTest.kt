package app.msime.android.data.custom

import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HelpcodeLibraryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val directory by lazy { File(folder.root, "helpcode/custom") }
    private val library by lazy { HelpcodeLibrary(CustomFiles(directory, "txt")) }

    private fun import(name: String, text: String, replace: Boolean = false) =
        library.import(name, text.byteInputStream(), replace)

    @Test
    fun onlyLinesTheEngineReadsAreCounted() {
        val text = "\uFEFF# name: 我的\r\n阿=ek\r\n锕=ja多余\r\n啊=k\r\n\r\n# 注释\r\n" +
            "阿=ab\r\n嗄=K\r\n吖=e1\r\n呵呵=aa\r\n=aa\r\n没有等号\r\n好=\r\n"
        assertEquals(Import.Saved("t", ImportDetail.TableStored(3, 6)), import("t.yaml", text))
        assertArrayEquals(text.toByteArray(), library.export("t"))
    }

    @Test
    fun aCharacterOutsideTheBasicPlaneIsOneCharacter() {
        assertEquals(Import.Saved("t", ImportDetail.TableStored(1, 0)), import("t.txt", "𠀀=ab\n"))
    }

    @Test
    fun aFileWithoutOneUsableLineIsNotSavedAndSaysWhere() {
        import("t.txt", "阿=ek\n")
        val outcome = import("t.txt", "# x\n阿 ek\n阿=12\n", replace = true)
        assertEquals(Import.Rejected(listOf(ImportProblem.NoTableLine(listOf(2, 3)))), outcome)
        assertEquals("阿=ek\n", String(library.export("t")!!))
    }

    @Test
    fun anEmptyFileIsNotSaved() {
        assertEquals(Import.Rejected(listOf(ImportProblem.NoTableLine(emptyList()))), import("t.txt", ""))
    }

    @Test
    fun linesThatAreNotUtf8AreSkipped() {
        val broken = byteArrayOf(0xB0.toByte(), '='.code.toByte(), 'e'.code.toByte(), '\n'.code.toByte())
        val bytes = broken + "阿=ek\n".toByteArray()
        assertEquals(
            Import.Saved("t", ImportDetail.TableStored(1, 1)),
            library.import("t.txt", bytes.inputStream(), false)
        )
    }

    @Test
    fun theListNamesEachTableFromItsFirstComments() {
        import("a.txt", "# name: 甲\n# name_en: A\n阿=ek\n")
        import("b.txt", "#name_en：B table\n阿=ek\n")
        import("c.txt", "阿=ek\n# name: 太晚\n")
        assertEquals(
            listOf(TableEntry("a", "甲"), TableEntry("b", "B table"), TableEntry("c", "c")),
            library.list()
        )
    }

    @Test
    fun sizeAndNameAreChecked() {
        assertEquals(Import.BadName, import("a|b.txt", "阿=ek"))
        assertEquals(Import.TooLarge, import("big.txt", "#".repeat(5 * 1024 * 1024 + 1)))
        assertEquals(emptyList<TableEntry>(), library.list())
    }

    @Test
    fun anExistingNameAsksFirst() {
        import("t.txt", "阿=ek\n")
        assertEquals(Import.Exists("t"), import("t.yml", "啊=ka\n"))
    }
}

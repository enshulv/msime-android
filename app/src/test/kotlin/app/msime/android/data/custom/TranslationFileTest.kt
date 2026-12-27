package app.msime.android.data.custom

import app.msime.android.data.CustomTranslations
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TranslationFileTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val target by lazy { File(folder.root, "custom_translations.txt") }
    private val translations by lazy { TranslationFile(target) }

    private fun import(text: String, replace: Boolean = false) = translations.import(text.byteInputStream(), replace)

    private fun stored(entries: Int, vararg badLines: Int) =
        Import.Saved("", ImportDetail.TranslationsStored(TranslationSummary(entries, badLines.toList())))

    @Test
    fun aFileIsStoredByteForByteAndCounted() {
        val text = "\uFEFF# 头\r\n\r\n你好\thi\r\n你好\thello\napple\t苹果\n"
        assertEquals(stored(2), import(text))
        assertArrayEquals(text.toByteArray(), translations.export())
        assertEquals(TranslationSummary(2, emptyList()), translations.summary())
    }

    @Test
    fun badLinesAreNamedByNumberAndTheRestIsKept() {
        val bytes = "# x\nno tab\n\tx\n".toByteArray() + byteArrayOf(0xC4.toByte(), 9, 'x'.code.toByte(), 10) +
            "y\t \nok\t好\n".toByteArray()
        assertEquals(stored(1, 2, 3, 4, 5), translations.import(bytes.inputStream(), false))
        assertEquals(TranslationSummary(1, listOf(2, 3, 4, 5)), translations.summary())
    }

    @Test
    fun aLongListOfBadLinesIsCut() {
        val outcome = import("a\tb\n" + "x\n".repeat(10))
        assertEquals(stored(1, *(2..11).toList().toIntArray()), outcome)
    }

    @Test
    fun aFileWithoutOneEntryLeavesTheCurrentOneAlone() {
        import("a\tb\n")
        assertEquals(
            Import.Rejected(listOf(ImportProblem.NoTranslationLine(listOf(1)))),
            import("nothing\n", replace = true)
        )
        assertEquals(
            Import.Rejected(listOf(ImportProblem.NoTranslationLine(emptyList()))),
            import("# 只有注释\n", replace = true)
        )
        assertEquals("a\tb\n", String(translations.export()!!))
    }

    @Test
    fun replacingAsksFirst() {
        import("a\tb\n")
        assertEquals(Import.Exists(""), import("c\td\n"))
        assertEquals(stored(1), import("c\td\n", replace = true))
        assertEquals("c\td\n", String(translations.export()!!))
    }

    @Test
    fun anOversizeFileIsRefused() {
        assertEquals(Import.TooLarge, import("a\tb\n" + "#".repeat(8 * 1024 * 1024)))
        assertNull(translations.export())
    }

    @Test
    fun theKeyboardReadsExactlyWhatTheImportCounted() {
        val bytes = "\uFEFF你好\thi; hello\r\nno tab\n".toByteArray() +
            byteArrayOf(0xC4.toByte(), 9, 'x'.code.toByte(), 10) + "apple\t苹果".toByteArray()
        val reader = CustomTranslations(target)
        assertEquals(stored(2, 2, 3), translations.import(bytes.inputStream(), false))
        assertEquals(CustomTranslations.Summary(entries = 2, badLines = 2), reader.summary())
        assertEquals("hi; hello", reader.lookup("你好"))
        assertEquals("苹果", reader.lookup("apple"))
    }

    @Test
    fun deletingLeavesNoFile() {
        import("a\tb\n")
        translations.delete()
        assertFalse(target.exists())
        assertNull(translations.summary())
    }
}

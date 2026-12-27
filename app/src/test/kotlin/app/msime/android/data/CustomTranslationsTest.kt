package app.msime.android.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CustomTranslationsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { File(folder.root, "custom_translations.txt") }

    private fun custom(content: String): CustomTranslations {
        file.writeText(content)
        return CustomTranslations(file)
    }

    @Test
    fun linesMapAWordToItsTranslation() {
        val words = custom("\uFEFF你好\thi; hello\r\n# 注释\n\napple\t苹果\nApple\tx\n")
        assertEquals("hi; hello", words.lookup("你好"))
        assertEquals("苹果", words.lookup("apple"))
        assertNull(words.lookup("# 注释"))
        assertEquals(CustomTranslations.Summary(entries = 3, badLines = 0), words.summary())
    }

    @Test
    fun theLastOfRepeatedLinesWins() {
        assertEquals("hello", custom("你好\thi\n你好\thello\n").lookup("你好"))
    }

    @Test
    fun linesWithoutBothSidesAreCountedAndSkipped() {
        val words = custom("no tab\n\tx\ny\t\n  \t  \nok\t好\n")
        assertEquals(CustomTranslations.Summary(entries = 1, badLines = 4), words.summary())
        assertNull(words.lookup("y"))
    }

    @Test
    fun aMissingFileHasNoWords() {
        val words = CustomTranslations(file)
        assertNull(words.lookup("你好"))
        assertEquals(CustomTranslations.Summary(0, 0), words.summary())
    }

    @Test
    fun replacingOrDeletingTheFileTakesEffectWithoutRestarting() {
        val words = custom("你好\thi\n")
        assertEquals("hi", words.lookup("你好"))
        file.writeText("你好\thowdy\n")
        assertEquals("howdy", words.lookup("你好"))
        file.delete()
        assertNull(words.lookup("你好"))
    }
}

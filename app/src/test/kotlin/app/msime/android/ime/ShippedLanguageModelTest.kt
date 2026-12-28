package app.msime.android.ime

import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ShippedLanguageModelTest {
    @get:Rule
    val folder = TemporaryFolder()

    private var content = "model"
    private var reads = 0

    private fun digestOf(text: String) =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun shipped(asset: () -> InputStream = { content.byteInputStream().also { reads++ } }) =
        ShippedLanguageModel(File(folder.root, "shipped"), { "${digestOf(content)}\n".byteInputStream() }, asset)

    @Test
    fun theModelIsUnpackedOnceAndKept() {
        val model = shipped()
        assertTrue(model.install())
        assertTrue(model.install())
        assertEquals("model", model.file.readText())
        assertEquals(1, reads)
    }

    @Test
    fun aDamagedCopyIsReplaced() {
        val model = shipped()
        model.install()
        model.file.writeText("mod")
        assertTrue(model.install())
        assertEquals("model", model.file.readText())
    }

    @Test
    fun aCopyOfTheSameSizeAndTimeIsNotReadAgain() {
        val model = shipped()
        model.install()
        val modified = model.file.lastModified()
        model.file.writeText("ledom")
        model.file.setLastModified(modified)
        assertTrue(model.install())
        assertEquals("ledom", model.file.readText())
    }

    @Test
    fun aCopyChangedSinceItWasCheckedIsReadAndReplaced() {
        val model = shipped()
        model.install()
        model.file.writeText("ledom")
        model.file.setLastModified(model.file.lastModified() - 60_000)
        assertTrue(model.install())
        assertEquals("model", model.file.readText())
    }

    @Test
    fun aNewerModelTakesThePlaceOfTheOldOne() {
        val model = shipped()
        model.install()
        val stale = File(model.file.parentFile, "older.lm").apply { writeText("old") }
        content = "newer model"
        assertTrue(model.install())
        assertEquals("newer model", model.file.readText())
        assertFalse(stale.exists())
    }

    @Test
    fun aBuildWithoutTheModelHasNone() {
        val model = shipped { throw FileNotFoundException("model/sc.lm") }
        assertFalse(model.install())
        assertFalse(model.file.exists())
    }

    @Test
    fun aCopyThatDoesNotFinishLeavesNothingBehind() {
        val model = shipped {
            object : InputStream() {
                override fun read(): Int = throw IOException("no space")
            }
        }
        assertFalse(model.install())
        assertEquals(emptyList<String>(), model.file.parentFile?.list().orEmpty().toList())
    }

    @Test
    fun anAssetThatDoesNotMatchItsDigestIsNotUsed() {
        val model = shipped { "damaged".byteInputStream() }
        assertFalse(model.install())
        assertFalse(model.file.exists())
    }
}

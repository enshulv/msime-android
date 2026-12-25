package app.msime.android.handwriting

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ZinniaRecognizerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val language = HandwritingLanguage.SIMPLIFIED
    private val model = syntheticModel("二" to 1f, "一" to 3f, "𠂇" to 2f)
    private val expected = Recognition.Candidates(listOf("一", "𠂇", "二"))

    private val store by lazy { zinniaModelStore(File(folder.root, "models")) }
    private val recognizer by lazy { ZinniaRecognizer(store) }

    private fun request(vararg strokes: Stroke) = RecognitionRequest(Ink(strokes.toList(), 400f, 300f), language, null)

    private val line = stroke(10 to 100, 300 to 100)

    private fun install(bytes: ByteArray = model) = recognizer.models.import(language, bytes.inputStream())

    @Test
    fun theRealEngineReadsInkThroughTheBridge() {
        assertTrue(install())
        assertEquals(RecognizerStatus.Ready, recognizer.status(language))
        assertEquals(expected, recognizer.recognize(request(line)))
        recognizer.release()
        assertEquals(expected, recognizer.recognize(request(line)))
    }

    @Test
    fun theAbilitiesAreSingleCharacterChineseOnly() {
        assertEquals(
            RecognizerAbilities(
                setOf(HandwritingLanguage.SIMPLIFIED),
                wholeLine = false,
                usesContext = false
            ),
            recognizer.abilities
        )
        assertEquals(RecognizerStatus.Unavailable, recognizer.status(HandwritingLanguage.ENGLISH))
    }

    @Test
    fun withoutAModelTheStatusOffersTheDownload() {
        assertEquals(RecognizerStatus.ModelMissing, recognizer.status(language))
        assertEquals(publishedModels[language], recognizer.models.offer(language))
    }

    @Test
    fun aDamagedModelIsReportedAsBrokenUntilReplaced() {
        assertTrue(install())
        store.installed(language)!!.writeText("damaged")
        assertEquals(Recognition.ModelBroken, recognizer.recognize(request(line)))
        assertEquals(RecognizerStatus.ModelBroken, recognizer.status(language))
        assertTrue(install())
        assertEquals(RecognizerStatus.Ready, recognizer.status(language))
    }

    @Test
    fun aFileThatIsNotAModelCannotBeImported() {
        assertFalse(install("junk".toByteArray()))
        assertNull(store.installed(language))
    }

    @Test
    fun deletingTheModelInUseReleasesItFirst() {
        install()
        recognizer.recognize(request(line))
        recognizer.models.delete(language)
        assertEquals(RecognizerStatus.ModelMissing, recognizer.status(language))
        assertEquals(Recognition.Failed, recognizer.recognize(request(line)))
    }

    @Test
    fun aNewModelReplacesTheLoadedOne() {
        install()
        recognizer.recognize(request(line))
        install(syntheticModel("三" to 1f))
        assertEquals(Recognition.Candidates(listOf("三")), recognizer.recognize(request(line)))
    }

    @Test
    fun tooManyStrokesAreRefused() {
        install()
        assertEquals(Recognition.TooManyStrokes, recognizer.recognize(request(*Array(65) { line })))
    }
}

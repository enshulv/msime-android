package app.msime.android.handwriting

import app.msime.android.R
import app.msime.android.resources.FetchResult
import app.msime.android.resources.HANDWRITING_ENGLISH
import app.msime.android.resources.HANDWRITING_MODEL_FILE
import app.msime.android.resources.HANDWRITING_SIMPLIFIED
import app.msime.android.resources.InstallResult
import app.msime.android.resources.OptionalResources
import app.msime.android.resources.resourceCatalog
import java.io.File
import java.util.concurrent.Executor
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

    private val downloads = QueuedExecutor()
    private val resources by lazy {
        OptionalResources(
            File(folder.root, "resources"),
            resourceCatalog,
            { _, _, _, _ -> FetchResult.FAILED },
            { false },
            Executor { it.run() },
            downloads
        )
    }
    private val recognizer by lazy { ZinniaRecognizer(resources) }

    private fun installed() = resources.ready(HANDWRITING_SIMPLIFIED)?.file(HANDWRITING_MODEL_FILE)

    private fun request(vararg strokes: Stroke) = RecognitionRequest(Ink(strokes.toList(), 400f, 300f), language, null)

    private val line = stroke(10 to 100, 300 to 100)

    private fun install(bytes: ByteArray = model) =
        resources.import(HANDWRITING_SIMPLIFIED, bytes.inputStream()) == InstallResult.INSTALLED

    @Test
    fun theRealEngineReadsInkThroughTheBridge() {
        assertTrue(install())
        assertEquals(RecognizerStatus.Ready, recognizer.status(language))
        assertEquals(expected, recognizer.recognize(request(line)))
        recognizer.release()
        assertEquals(expected, recognizer.recognize(request(line)))
    }

    @Test
    fun theAbilitiesAreSingleCharactersInBothLanguages() {
        assertEquals(
            RecognizerAbilities(
                setOf(HandwritingLanguage.SIMPLIFIED, HandwritingLanguage.ENGLISH),
                wholeLine = false,
                usesContext = false
            ),
            recognizer.abilities
        )
    }

    @Test
    fun withoutAModelTheStatusOffersTheDownload() {
        assertEquals(RecognizerStatus.ModelMissing, recognizer.status(language))
        assertEquals(
            ModelDownload(18_680_168, R.string.credit_tegaki, R.string.licence_lgpl),
            recognizer.offer(language)
        )
    }

    @Test
    fun theSimplifiedAndLatinModelsArePublishedAndTheLatinOneIsOurRelease() {
        val published = resourceCatalog.filter { it.id.startsWith("handwriting") }
        assertEquals(listOf(HANDWRITING_SIMPLIFIED, HANDWRITING_ENGLISH), published.map { it.id })
        assertEquals("45bb61a9a5e1ff571de9ac0711c316f29a064260feea6f5db6979ecd980498a3", published.first().sha256)
        assertEquals(
            "https://github.com/metasequoiaime/msime-android/releases/download/resources-v1/model",
            published.last().url
        )
    }

    @Test
    fun englishReadsItsOwnModelAndChineseKeepsIts() {
        install()
        val english = syntheticModel("a" to 1f).inputStream()
        assertEquals(InstallResult.INSTALLED, resources.import(HANDWRITING_ENGLISH, english))
        val asked = request(line).copy(language = HandwritingLanguage.ENGLISH)
        assertEquals(RecognizerStatus.Ready, recognizer.status(HandwritingLanguage.ENGLISH))
        assertEquals(Recognition.Candidates(listOf("a")), recognizer.recognize(asked))
        assertEquals(expected, recognizer.recognize(request(line)))
        assertEquals(Recognition.Candidates(listOf("a")), recognizer.recognize(asked))
    }

    @Test
    fun aRunningDownloadIsReportedWithItsProgress() {
        resources.download(HANDWRITING_SIMPLIFIED, false) {}
        assertEquals(RecognizerStatus.Downloading(0f), recognizer.status(language))
        downloads.runAll()
        assertEquals(RecognizerStatus.ModelMissing, recognizer.status(language))
    }

    @Test
    fun aDamagedModelIsReportedAsBrokenUntilReplaced() {
        assertTrue(install())
        installed()!!.writeText("damaged")
        assertEquals(Recognition.ModelBroken, recognizer.recognize(request(line)))
        assertEquals(RecognizerStatus.ModelBroken, recognizer.status(language))
        assertTrue(install())
        assertEquals(RecognizerStatus.Ready, recognizer.status(language))
        assertEquals(expected, recognizer.recognize(request(line)))
    }

    @Test
    fun aFileThatIsNotAModelCannotBeImported() {
        assertFalse(install("junk".toByteArray()))
        assertNull(installed())
    }

    @Test
    fun deletingTheModelInUseReleasesIt() {
        install()
        recognizer.recognize(request(line))
        resources.delete(HANDWRITING_SIMPLIFIED)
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

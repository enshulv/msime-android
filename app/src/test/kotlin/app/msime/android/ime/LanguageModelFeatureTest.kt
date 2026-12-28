package app.msime.android.ime

import app.msime.android.core.MsimeEngine
import app.msime.android.engine.Departure
import app.msime.android.engine.leave
import app.msime.android.resources.FetchResult
import app.msime.android.resources.LANGUAGE_MODEL
import app.msime.android.resources.OptionalResources
import app.msime.android.resources.ResourceFetcher
import app.msime.android.resources.resourceCatalog
import java.io.File
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.Executor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LanguageModelFeatureTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val engine = MsimeEngine()
    private val source = FakeSource()
    private val direct = Executor { it.run() }

    private class FakeSource : LanguageModelSource {
        var installed: String? = null
        var listener: (() -> Unit)? = null

        override fun path() = installed

        override fun observe(changed: () -> Unit): AutoCloseable {
            listener = changed
            return AutoCloseable { listener = null }
        }

        fun change(path: String?) {
            installed = path
            listener?.invoke()
        }
    }

    @Before
    fun loadDictionary() {
        engine.init(File("src/main/assets/dict/pinyin.msd").absolutePath, "", "")
    }

    @After
    fun release() {
        engine.close()
    }

    private fun sentences(): List<String> {
        engine.leave(Departure.CANCELLED)
        for (letter in "tashiyigehenhaoderen") engine.inputLetter(letter)
        return engine.candidates().filter { it.source == "sentence" }.map { it.text }
    }

    private fun modelFile(): String {
        val file = folder.newFile("sc.lm")
        file.writeBytes(Base64.getDecoder().decode(TINY_LANGUAGE_MODEL))
        return file.path
    }

    @Test
    fun theSentenceFollowsTheModelAsItIsInstalledAndRemoved() {
        LanguageModelFeature(engine, source, direct, direct)
        val without = sentences()
        assertEquals("他是一个很好的人", without.firstOrNull())

        source.change(modelFile())
        assertEquals(listOf("它是一个很好的人"), sentences())

        source.change(null)
        assertEquals(without, sentences())
    }

    @Test
    fun anInstalledModelIsUsedFromTheStart() {
        source.installed = modelFile()
        LanguageModelFeature(engine, source, direct, direct)
        assertEquals(listOf("它是一个很好的人"), sentences())
    }

    private fun shipped(): ShippedLanguageModel {
        val bytes = Base64.getDecoder().decode(TINY_LANGUAGE_MODEL)
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        return ShippedLanguageModel(folder.newFolder("shipped"), { digest.byteInputStream() }, { bytes.inputStream() })
    }

    @Test
    fun theShippedModelServesUntilAnotherIsInstalledAndAgainAfterIt() {
        val shipped = shipped()
        val preferred = PreferredLanguageModel(source, shipped)
        LanguageModelFeature(engine, preferred, direct, direct)
        assertEquals(listOf("它是一个很好的人"), sentences())
        assertEquals(shipped.file.path, preferred.path())

        val own = modelFile()
        source.change(own)
        assertEquals(own, preferred.path())

        source.change(null)
        assertEquals(shipped.file.path, preferred.path())
        assertEquals(listOf("它是一个很好的人"), sentences())
    }

    @Test
    fun aDownloadedModelThatWillNotOpenGivesWayToTheShippedOne() {
        source.installed = folder.newFile("broken.lm").apply { writeText("broken") }.path
        LanguageModelFeature(engine, PreferredLanguageModel(source, shipped()), direct, direct)
        assertEquals(listOf("它是一个很好的人"), sentences())
    }

    @Test
    fun nothingIsWatchedAfterTheServiceIsDestroyed() {
        val feature = LanguageModelFeature(engine, source, direct, direct)
        feature.destroyed()
        assertEquals(null, source.listener)
    }

    @Test
    fun theDownloadedModelIsFoundOnlyOnceItIsInstalled() {
        val root = folder.newFolder("resources")
        val fetcher = ResourceFetcher { _, _, _, _ -> FetchResult.FAILED }
        val resources = OptionalResources(root, resourceCatalog, fetcher, { false }, direct, direct)
        val source = DownloadedLanguageModel(resources)
        assertEquals(null, source.path())

        val directory = File(root, LANGUAGE_MODEL)
        File(directory, "g1").mkdirs()
        File(directory, "g1/sc.lm").writeText("model")
        File(directory, "current").writeText("g1\n20260629\n")
        assertEquals(File(directory, "g1/sc.lm").path, source.path())
    }
}

package app.msime.android.ime

import android.content.Context
import app.msime.android.core.AssetInstaller
import app.msime.android.engine.GlossFile
import app.msime.android.engine.openGloss
import app.msime.android.resources.ENGLISH_PHRASES
import app.msime.android.resources.OptionalResources
import app.msime.android.services.translation.DeferredTable
import app.msime.android.services.translation.TableSource
import java.io.File
import java.util.concurrent.Executor
import java.util.concurrent.Executors

class ShippedGlosses(private val context: Context, private val resources: OptionalResources, arrived: () -> Unit) :
    AutoCloseable {
    private val reader = Executors.newSingleThreadExecutor { Thread(it, "msime-gloss") }
    private val opened = HashMap<String, GlossFile>()
    private var closed = false
    private val background = Executor { task -> if (!closed) reader.execute(task) }
    private val main = Executor { task -> context.mainExecutor.execute { if (!closed) task.run() } }

    val chinese = deferred(arrived) { word, limit -> shipped("chinese_gloss.msd")?.texts(word, limit) }

    val english = deferred(arrived) { word, limit ->
        val words = shipped("english_gloss.msd")?.texts(word, limit).orEmpty()
        words.ifEmpty { listOfNotNull(phraseTable()?.phraseGloss(word)) }
    }

    val phonetics = deferred(arrived) { word, limit -> shipped("english_phonetics.msd")?.texts(word, limit) }

    private val watching = resources.observe(ENGLISH_PHRASES) {
        if (!closed) {
            reader.execute(::releaseImported)
            english.forget()
            arrived()
        }
    }

    private fun deferred(arrived: () -> Unit, source: TableSource) = DeferredTable(source, background, main, arrived)

    fun forget() {
        chinese.forget()
        english.forget()
        phonetics.forget()
    }

    private fun shippedDir() = AssetInstaller.dictDir(context)

    private fun shipped(name: String): GlossFile? = open(File(shippedDir(), name).path)

    private fun phraseTable(): GlossFile? = resources.englishPhrases()?.let(::open)

    private fun open(path: String): GlossFile? =
        opened[path] ?: File(path).takeIf { it.isFile }?.openGloss()?.also { opened[path] = it }

    private fun releaseImported() {
        val shipped = shippedDir()
        opened.keys.filter { File(it).parentFile != shipped }.forEach { opened.remove(it)?.close() }
    }

    override fun close() {
        if (closed) return
        closed = true
        watching.close()
        reader.execute {
            opened.values.forEach(GlossFile::close)
            opened.clear()
        }
        reader.shutdown()
    }
}

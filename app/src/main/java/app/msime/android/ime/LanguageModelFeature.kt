package app.msime.android.ime

import android.content.Context
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.LanguageModel
import app.msime.android.engine.useLanguageModel
import app.msime.android.resources.LANGUAGE_MODEL
import app.msime.android.resources.LANGUAGE_MODEL_FILE
import app.msime.android.resources.OptionalResources
import app.msime.android.resources.optionalResources
import java.io.File
import java.util.concurrent.Executor

interface LanguageModelSource {
    fun path(): String?

    fun admits(path: String): Boolean = true

    fun observe(changed: () -> Unit): AutoCloseable
}

class DownloadedLanguageModel(private val resources: OptionalResources) : LanguageModelSource {
    override fun path() = resources.ready(LANGUAGE_MODEL)?.file(LANGUAGE_MODEL_FILE)?.path

    override fun admits(path: String) = resources.verify(LANGUAGE_MODEL, File(path))

    override fun observe(changed: () -> Unit) = resources.observe(LANGUAGE_MODEL, changed)
}

fun languageModelFeature(context: Context, engine: MsimeEngine): LanguageModelFeature {
    val source = DownloadedLanguageModel(optionalResources(context))
    val background = Executor { Thread(it, "msime-language-model").start() }
    return LanguageModelFeature(engine, source, background, context.mainExecutor)
}

class LanguageModelFeature(engine: MsimeEngine, source: LanguageModelSource, background: Executor, main: Executor) :
    KeyboardFeature {
    private val loader = LanguageModelLoader(
        background,
        main,
        source::path,
        { path -> if (source.admits(path)) LanguageModel.open(path) else null },
        engine::useLanguageModel
    )
    private val watching = source.observe(loader::refresh)

    init {
        loader.refresh()
    }

    override fun destroyed() {
        watching.close()
        loader.close()
    }
}

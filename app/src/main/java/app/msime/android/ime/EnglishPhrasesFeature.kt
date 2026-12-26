package app.msime.android.ime

import app.msime.android.core.MsimeEngine
import app.msime.android.engine.loadEnglishPhrases
import app.msime.android.resources.ENGLISH_PHRASES
import app.msime.android.resources.ENGLISH_PHRASES_FILE
import app.msime.android.resources.OptionalResources

fun OptionalResources.englishPhrases(): String? = ready(ENGLISH_PHRASES)?.file(ENGLISH_PHRASES_FILE)?.path

class EnglishPhrasesFeature(private val engine: MsimeEngine, private val resources: OptionalResources) :
    KeyboardFeature {
    private val watching = resources.observe(ENGLISH_PHRASES, ::load)

    init {
        load()
    }

    private fun load() {
        engine.loadEnglishPhrases(resources.englishPhrases())
    }

    override fun destroyed() = watching.close()
}

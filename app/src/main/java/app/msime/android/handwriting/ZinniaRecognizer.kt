package app.msime.android.handwriting

import app.msime.android.engine.HandwritingModel
import java.io.File
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

fun zinniaModelStore(directory: File) = ModelStore(
    directory,
    validate = { file -> HandwritingModel.open(file)?.use { true } ?: false }
)

class ZinniaRecognizer(private val store: ModelStore) : HandwritingRecognizer {
    private val broken = ConcurrentHashMap.newKeySet<HandwritingLanguage>()
    private var loaded: Pair<HandwritingLanguage, HandwritingModel>? = null

    override val abilities = RecognizerAbilities(
        setOf(HandwritingLanguage.SIMPLIFIED),
        wholeLine = false,
        usesContext = false
    )

    override val models: HandwritingModels = object : HandwritingModels {
        override fun offer(language: HandwritingLanguage) = store.offer(language)

        override fun download(language: HandwritingLanguage, fetcher: ModelFetcher) =
            replaced(language, store.download(language, fetcher))

        override fun import(language: HandwritingLanguage, input: InputStream) =
            replaced(language, store.import(language, input))

        override fun delete(language: HandwritingLanguage) {
            release()
            store.delete(language)
            broken.remove(language)
        }

        override fun sizeBytes(language: HandwritingLanguage) = store.sizeBytes(language)

        override fun licence(language: HandwritingLanguage) = store.licence(language)
    }

    override fun status(language: HandwritingLanguage): RecognizerStatus {
        if (language !in abilities.languages || !HandwritingModel.available) return RecognizerStatus.Unavailable
        store.progress(language)?.let { return RecognizerStatus.Downloading(it) }
        return when {
            store.installed(language) == null -> RecognizerStatus.ModelMissing
            language in broken -> RecognizerStatus.ModelBroken
            else -> RecognizerStatus.Ready
        }
    }

    @Synchronized
    override fun recognize(request: RecognitionRequest): Recognition {
        val model = load(request.language)
            ?: return if (request.language in broken) Recognition.ModelBroken else Recognition.Failed
        val strokes = prepareForZinnia(request.ink) ?: return Recognition.TooManyStrokes
        val texts = model.recognize(ZINNIA_SIDE, ZINNIA_SIDE, strokes.strokeSizes, strokes.points, MAX_CANDIDATES)
        return if (texts == null) Recognition.Failed else Recognition.Candidates(texts)
    }

    @Synchronized
    override fun release() {
        loaded?.second?.close()
        loaded = null
    }

    private fun load(language: HandwritingLanguage): HandwritingModel? {
        loaded?.let { (current, model) -> if (current == language) return model }
        release()
        val file = store.installed(language) ?: return null
        val model = HandwritingModel.open(file)
        if (model == null) {
            broken.add(language)
            return null
        }
        loaded = language to model
        return model
    }

    private fun replaced(language: HandwritingLanguage, succeeded: Boolean): Boolean {
        if (succeeded) {
            release()
            broken.remove(language)
        }
        return succeeded
    }
}

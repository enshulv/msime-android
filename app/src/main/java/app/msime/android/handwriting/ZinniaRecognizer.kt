package app.msime.android.handwriting

import app.msime.android.engine.HandwritingModel
import app.msime.android.engine.handwritingAvailable
import app.msime.android.resources.HANDWRITING_ENGLISH
import app.msime.android.resources.HANDWRITING_MODEL_FILE
import app.msime.android.resources.HANDWRITING_SIMPLIFIED
import app.msime.android.resources.OptionalResources
import app.msime.android.resources.ResourceState
import java.io.File

private val HandwritingLanguage.resourceId: String
    get() = when (this) {
        HandwritingLanguage.SIMPLIFIED -> HANDWRITING_SIMPLIFIED
        HandwritingLanguage.ENGLISH -> HANDWRITING_ENGLISH
    }

class ZinniaRecognizer(private val resources: OptionalResources) : HandwritingRecognizer {
    @Volatile
    private var broken: File? = null
    private var loaded: Pair<File, HandwritingModel>? = null

    override val abilities = RecognizerAbilities(
        setOf(HandwritingLanguage.SIMPLIFIED, HandwritingLanguage.ENGLISH),
        wholeLine = false,
        usesContext = false
    )

    override fun offer(language: HandwritingLanguage): ModelDownload? {
        val id = language.resourceId
        val spec = resources.catalog.firstOrNull { it.id == id } ?: return null
        return ModelDownload(spec.bytes, spec.attribution, spec.licence)
    }

    override fun status(language: HandwritingLanguage): RecognizerStatus {
        val id = language.resourceId
        if (!handwritingAvailable) return RecognizerStatus.Unavailable
        val file = installed(id)
        if (file != null && file != broken) return RecognizerStatus.Ready
        val state = resources.state(id)
        return when {
            state is ResourceState.Downloading ->
                RecognizerStatus.Downloading((state.received.toFloat() / state.total).coerceIn(0f, 1f))

            file != null -> RecognizerStatus.ModelBroken

            else -> RecognizerStatus.ModelMissing
        }
    }

    @Synchronized
    override fun recognize(request: RecognitionRequest): Recognition {
        val file = installed(request.language.resourceId)
        val model = load(file)
            ?: return if (file != null && file == broken) Recognition.ModelBroken else Recognition.Failed
        val strokes = prepareForZinnia(request.ink) ?: return Recognition.TooManyStrokes
        val texts = model.recognize(ZINNIA_SIDE, ZINNIA_SIDE, strokes.strokeSizes, strokes.points, MAX_CANDIDATES)
        return if (texts == null) Recognition.Failed else Recognition.Candidates(texts)
    }

    @Synchronized
    override fun release() {
        loaded?.second?.close()
        loaded = null
    }

    private fun installed(id: String): File? = resources.ready(id)?.file(HANDWRITING_MODEL_FILE)

    private fun load(file: File?): HandwritingModel? {
        loaded?.let { (current, model) -> if (current == file) return model }
        release()
        if (file == null) return null
        val model = HandwritingModel.open(file)
        if (model == null) {
            broken = file
            return null
        }
        loaded = file to model
        return model
    }
}

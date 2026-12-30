package app.msime.android.services.voice

import android.content.Context
import app.msime.android.credentials.CredentialEditor
import app.msime.android.credentials.CredentialStatus
import app.msime.android.net.NetClient
import app.msime.android.services.voice.local.LocalAsrModel
import app.msime.android.services.voice.local.LocalVoice
import app.msime.android.settings.AsrProvider
import app.msime.android.settings.PolishProvider
import app.msime.android.settings.SecretKeys
import app.msime.android.settings.VoiceSettings
import app.msime.android.settings.tokenKey
import java.util.concurrent.Executor

private const val UPLOAD_LIMIT_SECONDS = 600L

fun voiceKeyMissing(context: Context, provider: AsrProvider): Boolean {
    val key = provider.tokenKey() ?: return false
    return CredentialEditor.open(context).status(key) !is CredentialStatus.Filled
}

class VoiceServices(
    private val settings: VoiceSettings,
    private val credentials: CredentialEditor,
    private val client: NetClient,
    private val background: Executor,
    private val scheduler: Scheduler,
    private val local: LocalVoice? = null
) {
    fun hasToken(): Boolean = settings.asrProvider.tokenKey()?.let(::filled) == true

    fun hasEndpoint(): Boolean = settings.asrEndpoint.isNotEmpty()

    fun localReady(): Boolean = local?.ready(localModel()) == true

    fun plan(allowPolish: Boolean): RecordingPlan {
        val provider = settings.asrProvider
        return RecordingPlan(
            recognizer = recognizer(provider, connectionTest = false),
            polisher = if (allowPolish) polisher() else null,
            streaming = provider.streaming,
            inlinePreedit = settings.inlinePreedit,
            maxBytes = if (provider.streaming) null else UPLOAD_LIMIT_SECONDS * BYTES_PER_SECOND,
            startCue = settings.startSound,
            endCue = settings.endSound,
            startVibration = settings.startVibration
        )
    }

    fun testConfiguration(done: (VoiceStatus?) -> Unit): Recognition =
        probeRecognizer(recognizer(settings.asrProvider, connectionTest = true), done)

    private fun recognizer(provider: AsrProvider, connectionTest: Boolean): Recognizer {
        if (provider == AsrProvider.LOCAL) return localRecognizer()
        val tokenKey = provider.tokenKey().orEmpty()
        if (provider == AsrProvider.DOUBAO) {
            val config = DoubaoConfig(
                endpoint = settings.asrEndpoint,
                tokenKey = tokenKey,
                appKey = SecretKeys.VoiceInputAsrAppKey.KEY,
                hasAppId = filled(SecretKeys.VoiceInputAsrAppKey.KEY),
                authMode = settings.doubaoAuthMode,
                resourceId = settings.resourceId,
                itn = settings.doubaoItn,
                punctuation = settings.doubaoPunctuation,
                smoothing = settings.doubaoSmoothing,
                secondPass = settings.doubaoSecondPass,
                boostingTable = settings.doubaoBoostingTable,
                connectionTest = connectionTest
            )
            return Doubao(config, client, scheduler)
        }
        val config = TranscriptionConfig(
            provider,
            settings.asrEndpoint,
            settings.asrModel,
            tokenKey,
            settings.language,
            connectionTest
        )
        return Transcription(config, client, background)
    }

    private fun localModel(): LocalAsrModel = LocalAsrModel.of(settings.localModel)

    private fun localRecognizer(): Recognizer =
        local?.recognizer(localModel(), settings.language) ?: unavailableRecognizer()

    private fun unavailableRecognizer(): Recognizer = object : Recognizer {
        override fun open(sink: RecognitionSink): Recognition {
            sink.failed(VoiceStatus.Problem(VoiceProblem.LOCAL_UNAVAILABLE))
            return object : Recognition {
                override fun feed(pcm: ByteArray) = Unit

                override fun finish() = Unit

                override fun cancel() = Unit
            }
        }
    }

    private fun polisher(): Polisher? {
        if (!settings.polishEnabled) return null
        val provider = settings.polishProvider
        val tokenKey = provider.tokenKey()
        if (!filled(tokenKey)) return null
        val endpoint = settings.polishEndpoint
        val model = settings.polishModel
        if (endpoint.isEmpty() || model.isEmpty()) return null
        val prompt = polishPrompt(settings.promptId, settings::customPrompt)
        val config = PolishConfig(provider.id, endpoint, model, tokenKey, settings.polishThinking, prompt)
        return ChatPolisher(config, client, background)
    }

    private fun filled(id: String): Boolean = credentials.status(id) is CredentialStatus.Filled
}

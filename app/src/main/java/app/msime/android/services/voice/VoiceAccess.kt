package app.msime.android.services.voice

import app.msime.android.settings.AsrProvider

enum class VoiceProblem(val opensSettings: Boolean = false) {
    NOT_SET_UP(opensSettings = true),
    PERMISSION_MISSING(opensSettings = true),
    CLOUD_BLOCKED,
    NEEDS_CONSENT(opensSettings = true),
    TOKEN_MISSING(opensSettings = true),
    KEY_ORIGIN(opensSettings = true),
    ENDPOINT_MISSING(opensSettings = true),
    LOCAL_UNAVAILABLE(opensSettings = true),
    FINISH_COMPOSING,
    CAPTURE_FAILED,
    MIC_BUSY,
    INCOMPLETE,
    UNREACHABLE,
    TIMED_OUT,
    BAD_RESPONSE,
    NO_MODEL_LIST,
    DOUBAO_KEY_REJECTED(opensSettings = true),
    DOUBAO_LEGACY_REJECTED(opensSettings = true),
    LOCAL_LOAD_FAILED(opensSettings = true),
    LOCAL_FAILED
}

class VoiceContext(
    val enabled: Boolean,
    val password: Boolean,
    val noLearning: Boolean,
    val composing: Boolean,
    val provider: AsrProvider,
    val permission: Boolean,
    val hasToken: Boolean,
    val hasEndpoint: Boolean,
    val localReady: Boolean,
    val consented: Boolean
) {
    val micVisible: Boolean get() = microphoneOffered(enabled, password, composing)
}

fun microphoneOffered(enabled: Boolean, password: Boolean, composing: Boolean): Boolean =
    enabled && !password && !composing

sealed interface VoiceAccess {
    object Hidden : VoiceAccess

    object NeedPermission : VoiceAccess

    data class Refused(val problem: VoiceProblem) : VoiceAccess

    data class Allowed(val polish: Boolean) : VoiceAccess
}

fun voiceAccess(context: VoiceContext): VoiceAccess = with(context) {
    val problem = when {
        composing -> VoiceProblem.FINISH_COMPOSING
        noLearning && provider.cloud -> VoiceProblem.CLOUD_BLOCKED
        !permission -> null
        provider.cloud && !hasToken -> VoiceProblem.TOKEN_MISSING
        provider.cloud && !hasEndpoint -> VoiceProblem.ENDPOINT_MISSING
        provider.cloud && !consented -> VoiceProblem.NEEDS_CONSENT
        !provider.cloud && !localReady -> VoiceProblem.LOCAL_UNAVAILABLE
        else -> null
    }
    when {
        !enabled || password -> VoiceAccess.Hidden
        problem != null -> VoiceAccess.Refused(problem)
        !permission -> VoiceAccess.NeedPermission
        else -> VoiceAccess.Allowed(polish = !noLearning)
    }
}

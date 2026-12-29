package app.msime.android.services.voice

import app.msime.android.R

fun VoiceStatus.text(words: (Int) -> String, rejected: (VoiceStatus.Rejected) -> String): String = when (this) {
    is VoiceStatus.Failed -> reason
    is VoiceStatus.Problem -> words(problemText(problem))
    is VoiceStatus.Rejected -> rejected(this)
}

fun problemText(problem: VoiceProblem): Int = when (problem) {
    VoiceProblem.NOT_SET_UP -> R.string.voice_not_set_up
    VoiceProblem.PERMISSION_MISSING -> R.string.voice_permission_missing
    VoiceProblem.CLOUD_BLOCKED -> R.string.voice_cloud_blocked
    VoiceProblem.NEEDS_CONSENT -> R.string.consent_needed
    VoiceProblem.TOKEN_MISSING -> R.string.voice_token_missing
    VoiceProblem.KEY_ORIGIN -> R.string.voice_key_origin
    VoiceProblem.ENDPOINT_MISSING -> R.string.voice_endpoint_missing
    VoiceProblem.LOCAL_UNAVAILABLE -> R.string.voice_local_unavailable
    VoiceProblem.FINISH_COMPOSING -> R.string.voice_finish_composing
    VoiceProblem.CAPTURE_FAILED -> R.string.voice_capture_failed
    VoiceProblem.MIC_BUSY -> R.string.voice_mic_busy
    VoiceProblem.INCOMPLETE -> R.string.voice_incomplete
    VoiceProblem.UNREACHABLE -> R.string.voice_unreachable
    VoiceProblem.TIMED_OUT -> R.string.voice_timed_out
    VoiceProblem.BAD_RESPONSE -> R.string.voice_bad_response
    VoiceProblem.DOUBAO_KEY_REJECTED -> R.string.voice_doubao_key_rejected
    VoiceProblem.DOUBAO_LEGACY_REJECTED -> R.string.voice_doubao_legacy_rejected
    VoiceProblem.LOCAL_LOAD_FAILED -> R.string.voice_local_load_failed
    VoiceProblem.LOCAL_FAILED -> R.string.voice_local_failed
    VoiceProblem.NO_MODEL_LIST -> R.string.voice_no_model_list
}

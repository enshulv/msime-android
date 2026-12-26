package app.msime.android.services.voice

import app.msime.android.net.FailureKind
import app.msime.android.net.NetRefusal
import app.msime.android.net.NetResult
import app.msime.android.net.reason

internal fun refusalStatus(reason: NetRefusal): VoiceStatus = VoiceStatus.Problem(
    when (reason) {
        NetRefusal.SENSITIVE_INPUT, NetRefusal.SWITCHED_OFF -> VoiceProblem.CLOUD_BLOCKED
        NetRefusal.NEEDS_CONSENT -> VoiceProblem.NEEDS_CONSENT
    }
)

internal fun failureStatus(failure: NetResult.Failure): VoiceStatus = when (failure.kind) {
    FailureKind.UNREACHABLE -> VoiceStatus.Problem(VoiceProblem.UNREACHABLE)

    FailureKind.TIMEOUT -> VoiceStatus.Problem(VoiceProblem.TIMED_OUT)

    FailureKind.CREDENTIAL_ORIGIN -> VoiceStatus.Problem(VoiceProblem.KEY_ORIGIN)

    FailureKind.CREDENTIAL_MISSING -> VoiceStatus.Problem(VoiceProblem.TOKEN_MISSING)

    FailureKind.REJECTED -> VoiceStatus.Rejected(failure.reason, failure.status, failure.code.orEmpty())

    FailureKind.TOO_LARGE, FailureKind.NOT_JSON, FailureKind.NO_CONTENT ->
        VoiceStatus.Problem(VoiceProblem.BAD_RESPONSE)
}

package app.msime.android.ime

import app.msime.android.R
import app.msime.android.panels.MicZone
import app.msime.android.panels.VoicePanelModel
import app.msime.android.services.describeRejection
import app.msime.android.services.voice.VoiceAccess
import app.msime.android.services.voice.VoiceContext
import app.msime.android.services.voice.VoicePhase
import app.msime.android.services.voice.VoiceProblem
import app.msime.android.services.voice.VoiceServices
import app.msime.android.services.voice.VoiceSession
import app.msime.android.services.voice.VoiceState
import app.msime.android.services.voice.VoiceStatus
import app.msime.android.services.voice.microphoneOffered
import app.msime.android.services.voice.text
import app.msime.android.services.voice.voiceAccess
import app.msime.android.settings.VoiceSettings

class EditorFacts(val password: Boolean, val noLearning: Boolean, val composing: Boolean)

class VoiceInput(
    private val settings: VoiceSettings,
    private val services: VoiceServices,
    private val session: VoiceSession,
    private val editor: () -> EditorFacts,
    private val permitted: () -> Boolean,
    private val askPermission: () -> Unit,
    private val openSetup: () -> Unit,
    private val consented: () -> Boolean
) {
    val micVisible: Boolean
        get() = editor().let {
            microphoneOffered(settings.enabled || settings.undecided, it.password, it.composing)
        }

    val ready: Boolean
        get() = voiceAccess(context()) is VoiceAccess.Allowed

    fun micTapped() {
        if (session.state.phase == VoicePhase.RECORDING) session.finish() else start()
    }

    fun micHeld() {
        if (session.state.phase != VoicePhase.RECORDING) start()
    }

    fun micReleased(zone: MicZone) {
        when {
            zone == MicZone.CANCEL -> if (session.state.phase == VoicePhase.RECORDING) session.cancel()
            zone == MicZone.LOCK && settings.holdLock -> session.lock()
            else -> session.finish()
        }
    }

    fun backPressed(): Boolean {
        if (session.state.phase != VoicePhase.RECORDING) return false
        session.cancel()
        return true
    }

    fun settingsChanged() {
        if (!settings.enabled) session.cancel()
    }

    private fun start() {
        if (settings.undecided) {
            if (micVisible) openSetup()
            return
        }
        when (val access = voiceAccess(context())) {
            VoiceAccess.Hidden -> Unit
            VoiceAccess.NeedPermission -> askPermission()
            is VoiceAccess.Refused -> session.refuse(access.problem)
            is VoiceAccess.Allowed -> session.start(services.plan(access.polish))
        }
    }

    private fun context(): VoiceContext {
        val facts = editor()
        return VoiceContext(
            enabled = settings.enabled,
            password = facts.password,
            noLearning = facts.noLearning,
            composing = facts.composing,
            provider = settings.asrProvider,
            permission = permitted(),
            hasToken = services.hasToken(),
            hasEndpoint = services.hasEndpoint(),
            localReady = services.localReady(),
            consented = consented()
        )
    }
}

fun voicePanelModel(
    state: VoiceState,
    holding: Boolean,
    lockOffered: Boolean,
    words: (Int) -> String
): VoicePanelModel? {
    val status = state.status
    val problem = (status as? VoiceStatus.Problem)?.problem
    val message = status?.text(words) { describeRejection(words, it.reason, it.status, it.code) }
    val phase = when (state.phase) {
        VoicePhase.IDLE -> null
        VoicePhase.RECORDING -> words(R.string.voice_listening)
        VoicePhase.RECOGNIZING -> words(R.string.voice_recognizing)
        VoicePhase.POLISHING -> words(R.string.voice_polishing)
    }
    val recording = state.phase == VoicePhase.RECORDING
    return VoicePanelModel(
        status = message ?: phase ?: return null,
        text = state.text,
        level = state.level,
        locked = state.locked,
        holding = holding && recording,
        lockOffered = lockOffered,
        showCancel = phase != null,
        showDone = recording,
        showSettings = problem?.opensSettings == true
    )
}

package app.msime.android.ime

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.inputmethod.EditorInfo
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.credentials.CredentialEditor
import app.msime.android.credentials.CredentialVault
import app.msime.android.engine.EngineScheme
import app.msime.android.engine.simplifiedText
import app.msime.android.keyboard.CandidateView
import app.msime.android.net.DiagnosticNetLog
import app.msime.android.net.NetClient
import app.msime.android.net.NetFeature
import app.msime.android.privacy.PrivacyGate
import app.msime.android.services.NetworkNotices
import app.msime.android.services.ai.AiContext
import app.msime.android.services.ai.AiProviders
import app.msime.android.services.cloud.CloudCandidates
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore

class OnlineSuggestions(
    context: Context,
    private val engine: () -> MsimeEngine,
    privacy: PrivacyGate,
    private val settings: SettingsStore,
    changed: () -> Unit,
    cloud: CloudCandidates = CloudCandidates(),
    private val mode: () -> Int
) : KeyboardFeature {
    private var candidateView: CandidateView? = null
    private var expandedView: View? = null
    private val handler = Handler(Looper.getMainLooper())
    private val client = NetClient(
        settings,
        NetworkNotices.gate(context, settings) { privacy.sensitive },
        context.mainExecutor,
        DiagnosticNetLog.of(context),
        credentials = CredentialVault.open(context)
    )
    private val suggestions = ExternalSuggestions(
        settings = settings,
        providers = AiProviders(settings, CredentialEditor.open(context)),
        client = client,
        context = AiContext { engine().simplifiedText(it) },
        privacy = privacy,
        timer = { millis, action ->
            val task = Runnable(action)
            handler.postDelayed(task, millis)
            val cancel = { handler.removeCallbacks(task) }
            cancel
        },
        sink = EngineSuggestionSink({ engine() }, ::browsing, changed),
        cloud = cloud
    )

    override fun wrote(text: String) = suggestions.onSelected(text, engine().composing())

    override fun attached(root: View) {
        candidateView = root.findViewById(R.id.candidate_view)
        expandedView = root.findViewById(R.id.expanded_container)
    }

    override fun viewUpdated() {
        val wanted =
            NetworkNotices.switchedOn(settings, NetFeature.CLOUD) || NetworkNotices.switchedOn(settings, NetFeature.AI)
        suggestions.onComposition(if (wanted && engine().composing()) snapshot() else null)
    }

    override fun inputViewFinished() = suggestions.onHidden()

    override fun inputStarted(info: EditorInfo?, restarting: Boolean) = suggestions.onEditorChanged()

    override fun destroyed() {
        suggestions.close()
        client.cancelAll()
    }

    private fun browsing() = expandedView?.visibility == View.VISIBLE || candidateView?.browsing == true

    private fun snapshot(): CompositionSnapshot? {
        val engine = engine()
        val number = engine.getOptionByKey(SettingKeys.AndroidEngineScheme.KEY)
        val scheme = EngineScheme.entries.firstOrNull { it.id == number } ?: EngineScheme.QUANPIN
        return engine.snapshot(scheme, mode())
    }
}

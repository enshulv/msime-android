package app.msime.android.home

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.text.format.Formatter
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import app.msime.android.R
import app.msime.android.resources.InstallResult
import app.msime.android.resources.SPEECH_DETECTOR
import app.msime.android.resources.optionalResources
import app.msime.android.services.OnlineFeature
import app.msime.android.services.voice.local.LocalAsrModel
import app.msime.android.services.voice.local.VoiceModelState
import app.msime.android.services.voice.local.voiceModelInstall
import app.msime.android.services.voice.voiceKeyMissing
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.VoiceSettings
import app.msime.android.settings.ui.ConsentPrompts
import app.msime.android.settings.ui.TraditionalDisplay
import app.msime.android.theme.Ui
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder

private const val TICK_MILLIS = 500L

class VoiceReadiness(
    private val activity: Activity,
    private val display: TraditionalDisplay,
    private val prompts: ConsentPrompts,
    private val notice: String
) {
    private val settings = VoiceSettings(SettingsStore(activity))
    private val resources = optionalResources(activity)
    private val install = voiceModelInstall(activity)
    private val status = label(14f)
    private val licence = label(12f)
    private val bar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal)
    private val button: MaterialButton = Ui.button(activity, "", true)
    private var action: () -> Unit = {}
    private val tick = Runnable { render() }

    val view = LinearLayout(activity)

    init {
        view.orientation = LinearLayout.VERTICAL
        view.setPadding(
            Ui.dp(activity, 18f),
            Ui.dp(activity, 10f),
            Ui.dp(activity, 18f),
            Ui.dp(activity, 14f)
        )
        status.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        bar.max = 100
        button.setOnClickListener { action() }
        listOf(status, bar, button, licence).forEach(view::addView)
    }

    val offersCheck: Boolean get() = settings.asrProvider.cloud || settings.polishEnabled

    fun render() {
        view.removeCallbacks(tick)
        bar.visibility = View.GONE
        button.visibility = View.GONE
        licence.visibility = View.GONE
        if (settings.asrProvider.cloud) renderCloud() else renderLocal()
        display.apply(view)
    }

    fun offerDownload() {
        val missing = modelState() as? VoiceModelState.Missing ?: return
        confirm(missing.bytes, "") {}
    }

    fun turnedOn() {
        val missing = if (settings.asrProvider.cloud) null else modelState() as? VoiceModelState.Missing
        when {
            missing != null -> confirm(missing.bytes, notice, ::askMicrophone)
            !permitted() -> explainMicrophone()
        }
    }

    private fun model() = LocalAsrModel.of(settings.localModel)

    private fun modelState() = install.state(model())

    private fun renderLocal() {
        licence.text = display.text(licenceLines())
        licence.visibility = View.VISIBLE
        when (val state = modelState()) {
            VoiceModelState.Ready -> renderReady()

            is VoiceModelState.Missing -> renderMissing(state)

            is VoiceModelState.Downloading -> progressing(
                activity.getString(R.string.voice_model_downloading, size(state.received), size(state.total)),
                (state.received * 100 / maxOf(state.total, 1)).toInt()
            )

            is VoiceModelState.Unpacking ->
                progressing(activity.getString(R.string.voice_model_unpacking, state.percent), state.percent)
        }
    }

    private fun renderMissing(state: VoiceModelState.Missing) {
        val failure = state.failure
        if (failure == null) {
            say(activity.getString(R.string.voice_model_missing, size(state.bytes)))
            offer(R.string.resources_download, ::offerDownload)
        } else {
            say(activity.getString(resultMessage(failure)))
            offer(R.string.voice_model_retry) { download(meteredAllowed = false) }
        }
    }

    private fun progressing(message: String, percent: Int) {
        say(message)
        bar.progress = percent
        bar.visibility = View.VISIBLE
        offer(R.string.resources_cancel) {
            install.cancel()
            render()
        }
        view.postDelayed(tick, TICK_MILLIS)
    }

    private fun renderCloud() {
        when {
            voiceKeyMissing(activity, settings.asrProvider) -> say(activity.getString(R.string.voice_key_missing))

            settings.asrEndpoint.isEmpty() -> say(activity.getString(R.string.voice_endpoint_missing_status))

            prompts.notices.pending(OnlineFeature.VOICE) -> {
                say(activity.getString(R.string.voice_consent_missing))
                offer(R.string.voice_consent_confirm) { prompts.ask(OnlineFeature.VOICE, accepted = ::render) }
            }

            else -> renderReady()
        }
    }

    private fun renderReady() {
        when {
            !settings.enabled -> say(activity.getString(R.string.voice_ready_when_on))

            !permitted() -> {
                say(activity.getString(R.string.voice_permission_missing))
                offer(R.string.voice_allow_microphone, ::askMicrophone)
            }

            else -> say(activity.getString(R.string.voice_ready))
        }
    }

    private fun confirm(bytes: Long, preface: String, closed: () -> Unit) {
        val body = activity.getString(R.string.voice_model_confirm_body, size(bytes))
        val facts = parts().joinToString("\n\n") {
            activity.getString(
                R.string.resources_facts,
                size(it.bytes),
                activity.getString(it.licence),
                activity.getString(it.attribution),
                it.url.orEmpty()
            )
        }
        val message = listOf(preface, body, facts).filter { it.isNotEmpty() }.joinToString("\n\n")
        show(
            MaterialAlertDialogBuilder(activity)
                .setTitle(display.text(activity.getString(R.string.voice_model_confirm_title)))
                .setMessage(display.text(message))
                .setPositiveButton(R.string.resources_download) { _, _ -> download(meteredAllowed = false) }
                .setNegativeButton(R.string.voice_model_later, null)
                .setOnDismissListener { closed() }
        )
    }

    private fun download(meteredAllowed: Boolean) {
        install.start(model(), meteredAllowed) { result ->
            if (activity.isFinishing || activity.isDestroyed) return@start
            if (result == InstallResult.NEEDS_METERED_CONSENT) askMetered()
            render()
        }
        render()
    }

    private fun askMetered() {
        val missing = modelState() as? VoiceModelState.Missing ?: return
        show(
            MaterialAlertDialogBuilder(activity)
                .setTitle(display.text(activity.getString(R.string.voice_model_confirm_title)))
                .setMessage(display.text(activity.getString(R.string.resources_metered, size(missing.bytes))))
                .setPositiveButton(R.string.resources_download) { _, _ -> download(meteredAllowed = true) }
                .setNegativeButton(R.string.cancel, null)
        )
    }

    private fun explainMicrophone() {
        show(
            MaterialAlertDialogBuilder(activity)
                .setTitle(display.text(activity.getString(R.string.voice_mic)))
                .setMessage(display.text(notice))
                .setPositiveButton(R.string.voice_allow_microphone) { _, _ -> askMicrophone() }
                .setNegativeButton(R.string.voice_model_later, null)
        )
    }

    private fun show(builder: MaterialAlertDialogBuilder) {
        val dialog = builder.show()
        dialog.window?.decorView?.let(display::apply)
    }

    private fun askMicrophone() {
        if (!permitted()) activity.startActivity(MicPermissionActivity.intent(activity))
    }

    private fun permitted() =
        activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun parts() = resources.catalog.filter { it.id == model().id || it.id == SPEECH_DETECTOR }

    private fun licenceLines(): String = parts().map {
        activity.getString(
            R.string.voice_model_licence,
            activity.getString(it.licence),
            activity.getString(it.attribution)
        )
    }.distinct().joinToString("\n")

    private fun say(message: String) {
        status.text = display.text(message)
    }

    private fun offer(label: Int, run: () -> Unit) {
        button.text = display.text(activity.getString(label))
        action = run
        button.visibility = View.VISIBLE
    }

    private fun size(bytes: Long) = Formatter.formatShortFileSize(activity, bytes)

    private fun label(sp: Float) = TextView(activity).apply {
        textSize = sp
        typeface = Ui.regular(activity)
    }
}

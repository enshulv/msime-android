package app.msime.android.panels

import android.content.Context
import android.content.res.Configuration
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import app.msime.android.R
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.Ui
import app.msime.android.theme.paintSurface

data class VoicePanelModel(
    val status: String,
    val text: String = "",
    val level: Float = 0f,
    val locked: Boolean = false,
    val holding: Boolean = false,
    val lockOffered: Boolean = false,
    val showCancel: Boolean = false,
    val showDone: Boolean = false,
    val showSettings: Boolean = false,
    val cancelLabel: Int = R.string.voice_cancel,
    val settingsLabel: Int = R.string.voice_open_settings
)

private const val TOUCH_DP = 48f

internal fun voiceLabel(context: Context, color: Int, sizeSp: Float): TextView = TextView(context).apply {
    setTextColor(color)
    setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
    typeface = Ui.regular(context)
    gravity = Gravity.CENTER
}

internal fun voiceButton(context: Context, color: Int, text: Int, action: () -> Unit): TextView =
    voiceLabel(context, color, 15f).apply {
        setText(text)
        minHeight = Ui.dp(context, TOUCH_DP)
        minWidth = Ui.dp(context, TOUCH_DP)
        setPadding(Ui.dp(context, 20f), 0, Ui.dp(context, 20f), 0)
        isClickable = true
        isFocusable = true
        setOnClickListener { action() }
    }

private fun View.shown(visible: Boolean) {
    visibility = if (visible) View.VISIBLE else View.GONE
}

class VoicePanelView(context: Context) : LinearLayout(context) {
    interface Listener {
        fun onCancel()

        fun onDone()

        fun onOpenSettings()
    }

    var listener: Listener? = null

    private val palette = ThemeManager.keyboardPalette(context)
    private val status = voiceLabel(context, palette.keyText, 15f)
    private val wave = VoiceWaveView(context, palette.activeBackground)
    private val heard = voiceLabel(context, palette.keyText, 17f)
    private val lockMark = voiceLabel(context, palette.activeBackground, 13f)
    private val cancelZone = voiceLabel(context, palette.candidateComment, 13f)
    private val lockZone = voiceLabel(context, palette.candidateComment, 13f)
    private val cancel = voiceButton(context, palette.activeBackground, R.string.voice_cancel) { listener?.onCancel() }
    private val done = voiceButton(context, palette.activeBackground, R.string.voice_done) { listener?.onDone() }
    private val settings = voiceButton(context, palette.activeBackground, R.string.voice_open_settings) {
        listener?.onOpenSettings()
    }

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        paintSurface(palette.keyboardColor)
        val sideways = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val pad = Ui.dp(context, if (sideways) 6f else 12f)
        setPadding(pad, pad, pad, pad)
        lockMark.setText(R.string.voice_locked)
        cancelZone.setText(R.string.voice_slide_cancel)
        lockZone.setText(R.string.voice_slide_lock)
        status.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        val actions = LinearLayout(context)
        actions.gravity = Gravity.CENTER
        actions.addView(cancel)
        actions.addView(settings)
        actions.addView(done)
        if (!sideways) addView(lockZone)
        addView(status)
        if (!sideways) addView(lockMark)
        addView(wave, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(context, if (sideways) 32f else 64f)))
        addView(heard, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        if (sideways) flank(actions) else addView(cancelZone)
        addView(actions, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun flank(actions: LinearLayout) {
        val gap = Ui.dp(context, 16f)
        for (hint in listOf(cancelZone, lockMark, lockZone)) hint.setPadding(gap, 0, gap, 0)
        actions.addView(cancelZone, 0)
        actions.addView(lockMark)
        actions.addView(lockZone)
    }

    fun render(model: VoicePanelModel) {
        status.text = model.status
        heard.text = model.text
        if (model.showDone) wave.push(model.level) else wave.reset()
        wave.shown(!model.showSettings)
        lockMark.shown(model.locked)
        cancelZone.shown(model.holding)
        lockZone.shown(model.holding && model.lockOffered)
        cancel.setText(model.cancelLabel)
        settings.setText(model.settingsLabel)
        cancel.shown(model.showCancel)
        done.shown(model.showDone)
        settings.shown(model.showSettings)
    }
}

package app.msime.android.panels

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import app.msime.android.R
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.Ui
import app.msime.android.theme.paintSurface

class VoiceHintView(context: Context) : LinearLayout(context) {
    var onAction: () -> Unit = {}
    var onClose: () -> Unit = {}

    private val palette = ThemeManager.keyboardPalette(context)
    private val message = voiceLabel(context, palette.keyText, 15f)
    private val action = voiceButton(context, palette.activeBackground, R.string.voice_open_settings) { onAction() }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        paintSurface(palette.clipboardEntry)
        visibility = View.GONE
        message.gravity = Gravity.START
        message.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        val pad = Ui.dp(context, 12f)
        message.setPadding(pad, 0, 0, 0)
        addView(message, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(action)
        addView(voiceButton(context, palette.activeBackground, R.string.voice_close) { onClose() })
    }

    fun render(model: VoicePanelModel?) {
        visibility = if (model == null) View.GONE else View.VISIBLE
        if (model == null) return
        message.text = model.status
        action.setText(model.settingsLabel)
        action.visibility = if (model.showSettings) View.VISIBLE else View.GONE
    }
}

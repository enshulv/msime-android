package app.msime.android.panels

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import app.msime.android.R
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.paintSurface

class VoiceCardView(context: Context) : LinearLayout(context) {
    var onCopy: (String) -> Unit = {}
    var onClose: () -> Unit = {}

    private val palette = ThemeManager.keyboardPalette(context)
    private val content = voiceLabel(context, palette.keyText, 15f)
    private var text = ""

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        paintSurface(palette.clipboardEntry)
        visibility = View.GONE
        content.gravity = Gravity.START
        content.maxLines = 3
        addView(content, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(voiceButton(context, palette.activeBackground, R.string.voice_copy) { onCopy(text) })
        addView(voiceButton(context, palette.activeBackground, R.string.voice_close) { onClose() })
    }

    fun render(card: String?) {
        text = card.orEmpty()
        content.text = text
        visibility = if (card == null) View.GONE else View.VISIBLE
    }
}

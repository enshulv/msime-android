package app.msime.android.home

import android.app.Activity
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import app.msime.android.R
import app.msime.android.theme.Design
import app.msime.android.theme.DesignRows
import app.msime.android.theme.Ui

private const val KEEP_MESSAGES = 30

internal fun Activity.bindPracticeMessages(field: EditText) {
    val colors = Design.colors(this)
    val send = findViewById<ImageButton>(R.id.composer_send)
    val messages = findViewById<LinearLayout>(R.id.messages)
    val first = messages.childCount
    val scroll = findViewById<ScrollView>(R.id.message_scroll)
    fun refresh() {
        val active = field.text.isNotBlank()
        send.isEnabled = active
        send.backgroundTintList = ColorStateList.valueOf(if (active) colors.primary else colors.surfaceContainerHighest)
        send.imageTintList = ColorStateList.valueOf(if (active) colors.onPrimary else colors.onSurfaceVariant)
    }
    field.doAfterTextChanged { refresh() }
    refresh()
    send.setOnClickListener {
        val value = field.text.toString().trim()
        if (value.isEmpty()) return@setOnClickListener
        val bubble = TextView(this)
        bubble.text = value
        bubble.typeface = Ui.regular(this)
        bubble.textSize = 15f
        bubble.includeFontPadding = false
        DesignRows.lineHeight(bubble, 15f, 1.45f)
        bubble.setTextColor(colors.onPrimary)
        bubble.background = Design.roundedCorners(this, colors.primary, floatArrayOf(20f, 20f, 6f, 20f))
        val horizontal = Ui.dp(this, 15f)
        val vertical = Ui.dp(this, 9f)
        bubble.setPadding(horizontal, vertical, horizontal, vertical)
        bubble.maxWidth = (resources.displayMetrics.widthPixels * 0.76f).toInt()
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        val params = LinearLayout.LayoutParams(wrap, wrap)
        params.gravity = Gravity.END
        params.topMargin = Ui.dp(this, 6f)
        if (messages.childCount - first >= KEEP_MESSAGES) messages.removeViewAt(first)
        messages.addView(bubble, params)
        field.text.clear()
        field.requestFocus()
        scroll.post { scroll.scrollTo(0, messages.height) }
    }
}

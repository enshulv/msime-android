/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.TextView
import app.msime.android.R
import app.msime.android.settings.HomeHints
import app.msime.android.theme.ThemeManager

private const val RECOVERABLE_MS = 60_000L
private const val HINT_MS = 5_000L
private const val HINT_TEXT_SP = 14f

class ClearRecovery(context: Context, private val sensitive: () -> Boolean, private val recover: () -> Unit) :
    KeyboardFeature {
    private val hints = HomeHints(context)
    private val handler = Handler(Looper.getMainLooper())
    private var strip: ViewGroup? = null
    private var hint: TextView? = null
    private var held: Cleared? = null
    private val expire = Runnable { forget() }
    private val hideHint = Runnable { removeHint() }

    val available: Boolean get() = held != null

    val offered: Cleared? get() = held

    fun keep(cleared: Cleared) {
        forget()
        if (sensitive()) return
        held = cleared
        handler.postDelayed(expire, RECOVERABLE_MS)
        offerHint()
    }

    fun take(): Cleared? = held.also { forget() }

    override fun attached(root: View) {
        removeHint()
        strip = root.findViewById(R.id.top_strip)
    }

    override fun inputStarted(info: EditorInfo?, restarting: Boolean) = forget()

    override fun inputViewFinished() = forget()

    override fun softKey() = forget()

    override fun wrote(text: String) = forget()

    override fun key(event: KeyEvent): Boolean {
        forget()
        return false
    }

    override fun destroyed() = forget()

    private fun forget() {
        held = null
        handler.removeCallbacks(expire)
        removeHint()
    }

    private fun offerHint() {
        val strip = strip?.takeIf { it.visibility == View.VISIBLE } ?: return
        if (!hints.takeRecoverHint()) return
        val palette = ThemeManager.keyboardPalette(strip.context)
        val line = TextView(strip.context)
        line.setText(R.string.clear_recover_hint)
        line.gravity = Gravity.CENTER
        line.textSize = HINT_TEXT_SP
        line.setTextColor(palette.candidateText)
        line.setBackgroundColor(palette.barColor)
        line.isClickable = true
        line.setOnClickListener { recover() }
        strip.addView(line, FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
        hint = line
        handler.postDelayed(hideHint, HINT_MS)
    }

    private fun removeHint() {
        handler.removeCallbacks(hideHint)
        hint?.let { (it.parent as? ViewGroup)?.removeView(it) }
        hint = null
    }
}

/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings.ui

import android.content.Context
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import app.msime.android.R
import app.msime.android.settings.SettingsStore
import app.msime.android.theme.Ui
import com.google.android.material.button.MaterialButton

class ScaleNames(val start: Int, val middle: Int?, val end: Int)

class SliderRow(
    context: Context,
    private val display: TraditionalDisplay,
    private val title: String,
    private val summary: String,
    private val scale: SliderScale,
    private val default: Long,
    private val current: () -> Long,
    private val words: (Long) -> String,
    private val preview: (Long?) -> Unit,
    private val commit: (Long) -> Unit,
    private val released: (View) -> Unit,
    private val names: ScaleNames
) : LinearLayout(context) {
    private val restore = MaterialButton(context, null, androidx.appcompat.R.attr.borderlessButtonStyle)
    private val bar = SeekBar(context)
    private var tracking = false
    private var chosen = default

    init {
        orientation = VERTICAL
        setPadding(0, Ui.dp(context, 8f), 0, Ui.dp(context, 8f))
        addView(header(context))
        bar.max = SliderScale.MAX
        colour(context)
        stepByKeysAndScreenReader()
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) moved(progress)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) {
                tracking = true
                chosen = current()
            }

            override fun onStopTrackingTouch(seekBar: SeekBar) {
                tracking = false
                settle()
                released(seekBar)
            }
        })
        addView(bar, LayoutParams(LayoutParams.MATCH_PARENT, Ui.dp(context, 40f)))
        addView(scaleNames(context))
        sync()
    }

    private fun colour(context: Context) {
        val accent = ColorStateList.valueOf(Ui.attrColor(context, androidx.appcompat.R.attr.colorPrimary))
        bar.thumbTintList = accent
        bar.progressTintList = accent
        bar.progressBackgroundTintList = ColorStateList.valueOf(
            Ui.attrColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant)
        )
    }

    fun sync() {
        if (tracking) return
        chosen = current()
        bar.progress = scale.progressOf(chosen)
        describe(chosen)
    }

    private fun header(context: Context): View {
        val header = LinearLayout(context)
        header.gravity = Gravity.CENTER_VERTICAL
        header.minimumHeight = Ui.dp(context, 40f)
        val name = TextView(context)
        name.text = display.text(title)
        name.textSize = 16f
        name.typeface = Ui.regular(context)
        header.addView(name, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        restore.text = display.text(context.getString(R.string.slider_reset))
        restore.textSize = 12f
        restore.minWidth = 0
        restore.minimumWidth = 0
        restore.setPadding(Ui.dp(context, 8f), 0, 0, 0)
        restore.setOnClickListener {
            commit(default)
            sync()
        }
        header.addView(restore)
        return header
    }

    private fun scaleNames(context: Context): View {
        val names = FrameLayout(context)
        names.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        names.setPadding(bar.paddingLeft, 0, bar.paddingRight, 0)
        for ((text, side) in listOfNotNull(
            this.names.start to Gravity.START,
            this.names.middle?.let { it to Gravity.CENTER_HORIZONTAL },
            this.names.end to Gravity.END
        )) {
            val name = caption(context, context.getString(text))
            names.addView(name, FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, side))
        }
        return names
    }

    private fun caption(context: Context, text: String): TextView {
        val view = TextView(context)
        view.text = display.text(text)
        view.textSize = 12f
        view.typeface = Ui.regular(context)
        return view
    }

    private fun moved(progress: Int) {
        val next = scale.valueAt(progress)
        val before = chosen
        chosen = next
        if (scale.side(next) == 0) bar.progress = scale.restingPlace()
        if (next == before) return
        if (crossedMiddle(before, next)) tick()
        describe(next)
        if (tracking) preview(next) else settle()
    }

    private fun crossedMiddle(before: Long, next: Long): Boolean {
        val from = scale.side(before)
        val to = scale.side(next)
        return from != 0 && from != to
    }

    private fun settle() {
        if (chosen == current()) preview(null) else commit(chosen)
        sync()
    }

    private fun step(direction: Int) {
        val next = scale.stepped(current(), direction)
        if (next != current()) commit(next)
        sync()
    }

    private fun describe(shown: Long) {
        val said = display.text(words(shown))
        restore.visibility = if (shown == default) View.INVISIBLE else View.VISIBLE
        val name = listOf(title, summary).filter { it.isNotEmpty() }.joinToString("，") { display.text(it) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            bar.contentDescription = name
            bar.stateDescription = said
        } else {
            bar.contentDescription = "$name，$said"
        }
    }

    @Suppress("DEPRECATION")
    private fun tick() {
        when (SettingsStore(context).hapticMode()) {
            SettingsStore.FEEDBACK_DISABLED -> Unit

            SettingsStore.FEEDBACK_ENABLED -> bar.performHapticFeedback(
                HapticFeedbackConstants.CLOCK_TICK,
                HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
            )

            else -> bar.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    private fun stepByKeysAndScreenReader() {
        bar.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
                val direction = when (action) {
                    AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> 1
                    AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> -1
                    else -> return super.performAccessibilityAction(host, action, args)
                }
                if (host.isEnabled) step(direction)
                return host.isEnabled
            }
        }
        bar.setOnKeyListener { _, code, event ->
            val direction = when (code) {
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_EQUALS -> 1
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MINUS -> -1
                else -> 0
            }
            if (direction != 0 && event.action == KeyEvent.ACTION_DOWN) step(direction)
            direction != 0
        }
    }
}

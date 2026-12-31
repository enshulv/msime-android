/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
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
import app.msime.android.theme.Design
import app.msime.android.theme.Ui
import com.google.android.material.button.MaterialButton

private const val HEADER_TOP_DP = 2f

class ScaleNames(val start: Int, val middle: Int?, val end: Int)

private class DesignSeekThumb(private val context: Context) : Drawable() {
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val dp3 get() = context.resources.displayMetrics.density

    override fun draw(canvas: Canvas) {
        val colors = Design.colors(context)
        val bounds = bounds
        val radius = bounds.width() / 2f
        ring.color = colors.card
        rect.set(bounds)
        canvas.drawRoundRect(rect, radius, radius, ring)
        val inner = 4f * dp3
        val left = bounds.exactCenterX() - inner / 2f
        bar.color = colors.primary
        canvas.drawRoundRect(left, bounds.top.toFloat(), left + inner, bounds.bottom.toFloat(), 2f * dp3, 2f * dp3, bar)
    }

    override fun getIntrinsicWidth(): Int = (14 * dp3).toInt()

    override fun getIntrinsicHeight(): Int = (28 * dp3).toInt()

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    override fun setTintList(tint: ColorStateList?) = Unit

    override fun setTint(tintColor: Int) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

private class ValueLabel(context: Context) : View(context) {
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            14f,
            context.resources.displayMetrics
        )
        typeface = Ui.medium(context)
    }
    private var words: String = ""

    init {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun set(words: CharSequence) {
        val text = words.toString()
        if (this.words == text) return
        this.words = text
        paint.color = Design.colors(context).primary
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = (paint.measureText(words) + context.resources.displayMetrics.density * 2f).toInt()
        val height = Ui.dp(context, 20f)
        setMeasuredDimension(resolveSize(width, widthMeasureSpec), resolveSize(height, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        val fm = paint.fontMetrics
        val baseline = height / 2f - (fm.ascent + fm.descent) / 2f
        canvas.drawText(words, width - paint.measureText(words), baseline, paint)
    }
}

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
    private val value = ValueLabel(context)
    private val bar = SeekBar(context)
    private var tracking = false
    private var chosen = default

    init {
        orientation = VERTICAL
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        setPadding(
            Ui.dp(context, Design.ROW_INSET_DP),
            Ui.dp(context, HEADER_TOP_DP),
            Ui.dp(context, Design.ROW_INSET_DP),
            Ui.dp(context, Design.ROW_COLUMN_VERTICAL_DP)
        )
        addView(header(context), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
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
        val barParams = LayoutParams(LayoutParams.MATCH_PARENT, Ui.dp(context, Design.SLIDER_HEIGHT_DP))
        addView(bar, barParams)
        addView(scaleNames(context), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        sync()
    }

    private fun colour(context: Context) {
        val colors = Design.colors(context)
        val accent = ColorStateList.valueOf(colors.primary)
        bar.progressDrawable = context.getDrawable(R.drawable.design_slider_progress)
        bar.thumb = DesignSeekThumb(context)
        bar.thumbTintList = accent
        bar.progressTintList = accent
        bar.progressBackgroundTintList = ColorStateList.valueOf(colors.secondaryContainer)
        bar.splitTrack = false
        bar.setPadding(Ui.dp(context, 7f), 0, Ui.dp(context, 7f), 0)
        bar.minimumHeight = Ui.dp(context, Design.SLIDER_HEIGHT_DP)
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
        header.minimumHeight = Ui.dp(context, Design.TOUCH_TARGET_DP)
        val name = TextView(context)
        name.text = display.text(title)
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, Design.ROW_TITLE_SP)
        name.typeface = Ui.regular(context)
        name.setTextColor(Design.colors(context).onSurface)
        name.includeFontPadding = false
        name.maxLines = 1
        name.ellipsize = TextUtils.TruncateAt.END
        header.addView(name, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        header.addView(value, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        restore.text = display.text(context.getString(R.string.slider_reset))
        restore.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        restore.typeface = Ui.medium(context)
        restore.setTextColor(Design.colors(context).primary)
        restore.backgroundTintList = ColorStateList.valueOf(0)
        restore.insetTop = 0
        restore.insetBottom = 0
        restore.minWidth = 0
        restore.minimumWidth = 0
        restore.minHeight = Ui.dp(context, Design.TOUCH_TARGET_DP)
        restore.setPadding(Ui.dp(context, 8f), 0, 0, 0)
        restore.setOnClickListener {
            commit(default)
            sync()
        }
        header.addView(restore)
        header.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        return header
    }

    private fun scaleNames(context: Context): View {
        val names = FrameLayout(context)
        names.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        names.setPadding(0, Ui.dp(context, 4f), 0, 0)
        for ((text, side) in listOfNotNull(
            this.names.start to Gravity.START,
            this.names.middle?.let { it to Gravity.CENTER_HORIZONTAL },
            this.names.end to Gravity.END
        )) {
            val name = caption(context, context.getString(text))
            names.addView(name, FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, side))
        }
        names.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        return names
    }

    private fun caption(context: Context, text: String): TextView {
        val view = TextView(context)
        view.text = display.text(text)
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        view.typeface = Ui.regular(context)
        view.setTextColor(Design.colors(context).onSurfaceVariant)
        view.includeFontPadding = false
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
        value.set(said)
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

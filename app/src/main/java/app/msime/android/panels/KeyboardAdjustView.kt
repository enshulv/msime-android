/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import app.msime.android.R
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.Ui

private const val HANDLE_DP = 48f
private const val GRIP_WIDTH_DP = 56f
private const val GRIP_HEIGHT_DP = 5f
private const val GRIP_GAP_DP = 2f
private const val BUTTON_WIDTH_DP = 104f
private const val SCRIM_ALPHA = 0xB3
private const val TAG_PAD_X_DP = 12f
private const val TAG_PAD_Y_DP = 8f
private const val NUDGE_DP = 8f

class KeyboardAdjustView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    FrameLayout(context, attrs) {

    enum class Edge { TOP, BOTTOM }

    interface Listener {
        fun onDragStart()
        fun onDrag(edge: Edge, up: Float)
        fun onRestore()
        fun onDone()
    }

    var listener: Listener? = null
    private var held: Edge? = null
    private var heldAt = 0f

    private val top = handle(Edge.TOP, R.string.adjust_height, Gravity.TOP)
    private val bottom = handle(Edge.BOTTOM, R.string.adjust_lift, Gravity.BOTTOM)
    private val restore = button(R.string.toolbar_restore) { listener?.onRestore() }
    private val done = button(R.string.toolbar_done) { listener?.onDone() }

    init {
        isClickable = true
        addView(top)
        addView(bottom)
        val buttons = LinearLayout(context).apply {
            gravity = Gravity.CENTER
            addView(restore, LinearLayout.LayoutParams(Ui.dp(context, BUTTON_WIDTH_DP), Ui.dp(context, HANDLE_DP)))
            addView(View(context), LinearLayout.LayoutParams(Ui.dp(context, HANDLE_DP), 0))
            addView(done, LinearLayout.LayoutParams(Ui.dp(context, BUTTON_WIDTH_DP), Ui.dp(context, HANDLE_DP)))
        }
        addView(buttons, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
    }

    fun show() {
        held = null
        val palette = ThemeManager.keyboardPalette(context)
        setBackgroundColor(palette.keyboardColor and 0x00FFFFFF or (SCRIM_ALPHA shl 24))
        listOf(restore, done).forEach {
            it.setTextColor(palette.accentKeyText)
            it.background = pill(palette.accentKeyBackground)
        }
        listOf(top, bottom).forEach { handle ->
            val tag = handle.getChildAt(0) as LinearLayout
            tag.background = pill(palette.keyboardColor or (0xFF shl 24))
            (tag.getChildAt(0) as View).background = pill(palette.candidateText)
            (tag.getChildAt(1) as TextView).setTextColor(palette.candidateText)
        }
        visibility = VISIBLE
    }

    fun hide() {
        held = null
        visibility = GONE
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                held = if (event.y < Ui.dp(context, HANDLE_DP)) Edge.TOP else Edge.BOTTOM
                heldAt = event.rawY
                listener?.onDragStart()
            }

            MotionEvent.ACTION_MOVE -> held?.let { listener?.onDrag(it, heldAt - event.rawY) }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> held = null
        }
        return true
    }

    private fun handle(edge: Edge, name: Int, gravity: Int): LinearLayout {
        val grip = View(context)
        val label = TextView(context).apply {
            setText(name)
            textSize = 12f
            includeFontPadding = false
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val tag = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            this.gravity = Gravity.CENTER_HORIZONTAL
            val x = Ui.dp(context, TAG_PAD_X_DP)
            val y = Ui.dp(context, TAG_PAD_Y_DP)
            setPadding(x, y, x, y)
            addView(grip, LinearLayout.LayoutParams(Ui.dp(context, GRIP_WIDTH_DP), Ui.dp(context, GRIP_HEIGHT_DP)))
            addView(
                label,
                LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                    topMargin = Ui.dp(context, GRIP_GAP_DP)
                }
            )
        }
        return LinearLayout(context).apply {
            this.gravity = Gravity.CENTER
            contentDescription = context.getString(name)
            isFocusable = true
            addView(tag, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
            accessibilityDelegate = nudges(edge)
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, Ui.dp(context, HANDLE_DP), gravity)
        }
    }

    private fun nudges(edge: Edge) = object : AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            listOf(
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD to R.string.adjust_taller,
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD to R.string.adjust_shorter
            ).forEach { (id, label) ->
                info.addAction(AccessibilityNodeInfo.AccessibilityAction(id, context.getString(label)))
            }
        }

        override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
            val step = Ui.dp(context, NUDGE_DP).toFloat()
            val up = when (action) {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> step
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> -step
                else -> return super.performAccessibilityAction(host, action, args)
            }
            listener?.onDragStart()
            listener?.onDrag(edge, up)
            return true
        }
    }

    private fun button(label: Int, onClick: () -> Unit) = TextView(context).apply {
        setText(label)
        textSize = 14f
        typeface = Ui.medium(context)
        gravity = Gravity.CENTER
        setOnClickListener { onClick() }
    }

    private fun pill(color: Int) = GradientDrawable().apply {
        cornerRadius = Ui.dp(context, HANDLE_DP).toFloat()
        setColor(color)
    }
}

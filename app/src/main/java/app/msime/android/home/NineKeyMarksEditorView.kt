/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import app.msime.android.R
import app.msime.android.settings.NineKeyMarks
import app.msime.android.settings.pageToast
import app.msime.android.theme.Ui
import kotlin.math.roundToInt

private const val ROW_DP = 52f
private const val TOUCH_DP = 48f
private const val EDGE_DP = 56f
private const val PADDING_DP = 16f
private const val TEXT_SP = 18f
private const val LIFTED_DP = 6f

@SuppressLint("ViewConstructor")
class NineKeyMarksEditorView(context: Context, private val marks: NineKeyMarks) : LinearLayout(context) {
    private val card = Ui.card(context)
    private val rows = card.getChildAt(0) as LinearLayout
    private val field = EditText(context).apply {
        setHint(R.string.nine_marks_hint)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_ACTION_DONE
        isSingleLine = true
        setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_DONE) add()
            action == EditorInfo.IME_ACTION_DONE
        }
    }

    init {
        orientation = VERTICAL
        val padding = Ui.dp(context, PADDING_DP)
        setPadding(padding, padding, padding, padding)
        addView(card)
        val adding = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(field, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            addView(button(R.string.nine_marks_add) { add() })
        }
        addView(adding)
        addView(
            button(R.string.nine_marks_restore) {
                marks.restore()
                show()
            }
        )
        show()
    }

    private fun show() {
        rows.removeAllViews()
        val shown = marks.read()
        shown.forEachIndexed { index, mark -> rows.addView(row(index, mark, shown.size)) }
    }

    private fun add() {
        val mark = field.text.toString().trim()
        when (marks.refusal(mark)) {
            null -> {
                marks.write(marks.read() + mark)
                field.text.clear()
                show()
            }

            NineKeyMarks.Refusal.EMPTY -> Unit

            NineKeyMarks.Refusal.TOO_LONG -> context.pageToast(R.string.nine_marks_too_long)

            NineKeyMarks.Refusal.REPEATED -> context.pageToast(R.string.nine_marks_repeated)

            NineKeyMarks.Refusal.FULL -> context.pageToast(R.string.nine_marks_full)
        }
    }

    private fun move(from: Int, to: Int) {
        val order = marks.read().toMutableList()
        if (from !in order.indices) return
        order.add(to.coerceIn(0, order.lastIndex), order.removeAt(from))
        marks.write(order)
        show()
    }

    private fun delete(index: Int) {
        val order = marks.read().toMutableList()
        if (order.size <= 1) return context.pageToast(R.string.nine_marks_last)
        order.removeAt(index)
        marks.write(order)
        show()
    }

    private fun row(index: Int, mark: String, count: Int): View {
        val row = LinearLayout(context)
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(
            Ui.dp(context, 18f),
            Ui.dp(context, 10f),
            Ui.dp(context, 18f),
            Ui.dp(context, 10f)
        )
        row.minimumHeight = Ui.dp(context, 60f)
        val handle = TextView(context).apply {
            text = "≡"
            textSize = TEXT_SP
            gravity = Gravity.CENTER
            contentDescription = context.getString(R.string.nine_marks_drag, mark)
        }
        drags(handle, row, index)
        if (index > 0) {
            ViewCompat.addAccessibilityAction(handle, context.getString(R.string.nine_marks_move_up)) { _, _ ->
                move(index, index - 1)
                true
            }
        }
        if (index < count - 1) {
            ViewCompat.addAccessibilityAction(handle, context.getString(R.string.nine_marks_move_down)) { _, _ ->
                move(index, index + 1)
                true
            }
        }
        val label = TextView(context).apply {
            text = mark
            textSize = TEXT_SP
            typeface = Ui.regular(context)
        }
        val remove = ImageView(context).apply {
            setImageResource(R.drawable.ic_close)
            setColorFilter(label.currentTextColor)
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = context.getString(R.string.nine_marks_delete, mark)
            isFocusable = true
            setOnClickListener { delete(index) }
        }
        val touch = Ui.dp(context, TOUCH_DP)
        val height = Ui.dp(context, ROW_DP)
        row.addView(handle, LayoutParams(touch, height))
        row.addView(label, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        row.addView(remove, LayoutParams(touch, height))
        return row
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun drags(handle: View, row: View, index: Int) {
        var grabbed = 0f
        handle.setOnTouchListener { _, event ->
            val scroll = parent as? ScrollView
            val at = event.rawY + (scroll?.scrollY ?: 0)
            val travelled = at - grabbed
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    grabbed = at
                    scroll?.requestDisallowInterceptTouchEvent(true)
                    row.translationZ = Ui.dp(context, LIFTED_DP).toFloat()
                    row.isPressed = true
                }

                MotionEvent.ACTION_MOVE -> {
                    row.translationY = travelled.coerceIn(-row.top.toFloat(), (rows.height - row.bottom).toFloat())
                    scroll?.let { follow(it, event.rawY) }
                }

                MotionEvent.ACTION_UP -> move(index, index + (row.translationY / row.height).roundToInt())

                MotionEvent.ACTION_CANCEL -> show()
            }
            true
        }
    }

    private fun follow(scroll: ScrollView, rawY: Float) {
        val visible = Rect()
        scroll.getGlobalVisibleRect(visible)
        val edge = Ui.dp(context, EDGE_DP)
        val step = Ui.dp(context, ROW_DP) / 4
        if (rawY < visible.top + edge) scroll.scrollBy(0, -step)
        if (rawY > visible.bottom - edge) scroll.scrollBy(0, step)
    }

    private fun button(label: Int, onClick: () -> Unit): TextView = TextView(context).apply {
        setText(label)
        textSize = 14f
        typeface = Ui.medium(context)
        setTextColor(Ui.attrColor(context, com.google.android.material.R.attr.colorPrimary))
        gravity = Gravity.CENTER
        minHeight = Ui.dp(context, TOUCH_DP)
        minWidth = Ui.dp(context, TOUCH_DP)
        val padding = Ui.dp(context, PADDING_DP)
        setPadding(padding, 0, padding, 0)
        setBackgroundResource(android.R.drawable.list_selector_background)
        setOnClickListener { onClick() }
    }
}

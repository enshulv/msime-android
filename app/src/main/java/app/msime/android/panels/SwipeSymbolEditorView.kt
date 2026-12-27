/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.util.AttributeSet
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import app.msime.android.R
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.SwipeTable
import app.msime.android.theme.Ui

private const val KEY_HEIGHT_DP = 56f
private const val SIDE_MARGIN_DP = 16f
private const val KEYS_IN_TOP_ROW = 10

class SwipeSymbolEditorView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    var onChanged: (Map<String, String>) -> Unit = {}
    private var table = SwipeTable(emptyMap())
    private var chinesePunctuation = true

    private val factory: List<List<Pair<String, String>>> = KeyboardLayouts.qwerty().mapNotNull { row ->
        row.filter { it.action is KeyAction.Letter }.map { it.label to it.subLabel }.ifEmpty { null }
    }

    init {
        orientation = VERTICAL
    }

    fun show(shown: SwipeTable, chinesePunctuation: Boolean) {
        table = shown
        this.chinesePunctuation = chinesePunctuation
        removeAllViews()
        factory.forEach { addView(row(it)) }
        addView(
            Ui.button(context, context.getString(R.string.swipe_symbols_restore_all), true).apply {
                setOnClickListener { change(SwipeTable(emptyMap())) }
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    marginStart = Ui.dp(context, SIDE_MARGIN_DP)
                    marginEnd = Ui.dp(context, SIDE_MARGIN_DP)
                }
            }
        )
    }

    private fun row(keys: List<Pair<String, String>>) = LinearLayout(context).apply {
        gravity = Gravity.CENTER
        weightSum = KEYS_IN_TOP_ROW.toFloat()
        keys.forEach { (letter, symbol) ->
            val face = table.face(letter, symbol, chinesePunctuation)
            addView(
                TextView(context).apply {
                    text = context.getString(R.string.swipe_symbols_key, letter, face)
                    contentDescription = "$letter $face"
                    gravity = Gravity.CENTER
                    setBackgroundResource(android.R.drawable.list_selector_background)
                    setOnClickListener { edit(letter) }
                },
                LayoutParams(0, Ui.dp(context, KEY_HEIGHT_DP), 1f)
            )
        }
    }

    private fun edit(letter: String) {
        val input = EditText(context).apply { setText(table.entries[letter].orEmpty()) }
        val dialog = AlertDialog.Builder(context)
            .setTitle(context.getString(R.string.swipe_symbols_edit, letter))
            .setView(input)
            .setPositiveButton(android.R.string.ok) { _, _ -> change(table.with(letter, input.text.toString())) }
            .setNeutralButton(R.string.swipe_symbols_empty) { _, _ -> change(table.with(letter, "")) }
            .setNegativeButton(R.string.swipe_symbols_default) { _, _ -> change(table.with(letter, null)) }
            .show()
        val confirm = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        confirm.isEnabled = SwipeTable.accepts(input.text.toString())
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit

            override fun afterTextChanged(s: Editable?) {
                confirm.isEnabled = SwipeTable.accepts(s?.toString().orEmpty())
            }
        })
    }

    private fun change(changed: SwipeTable) {
        show(changed, chinesePunctuation)
        onChanged(changed.entries)
    }
}

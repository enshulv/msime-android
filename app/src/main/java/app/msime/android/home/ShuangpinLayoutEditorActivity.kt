/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import app.msime.android.R
import app.msime.android.data.custom.builtinShuangpinLayout
import app.msime.android.data.custom.shuangpinLayouts
import app.msime.android.theme.Ui
import com.google.android.material.dialog.MaterialAlertDialogBuilder

class ShuangpinLayoutEditorActivity : SubPageActivity() {
    private val library by lazy { shuangpinLayouts(filesDir) }

    override fun onCreate(savedInstanceState: Bundle?) {
        title = intent.getStringExtra(EXTRA_NAME)
        super.onCreate(savedInstanceState)
        if (intent.getStringExtra(EXTRA_NAME) == null) finish()
    }

    override fun content(): View {
        val name = intent.getStringExtra(EXTRA_NAME).orEmpty()
        val field = EditText(this).apply {
            id = R.id.custom_layout_text
            typeface = Typeface.MONOSPACE
            gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setHorizontallyScrolling(true)
        }
        field.setText(initialText(name))
        val save = Ui.button(this, getString(R.string.custom_save), false)
        save.setOnClickListener { save(name, field.text.toString()) }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(save)
            addView(field, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        }
    }

    private fun initialText(name: String): String {
        val template = intent.getIntExtra(EXTRA_TEMPLATE, NO_TEMPLATE)
        return if (template == NO_TEMPLATE) library.text(name).orEmpty() else builtinShuangpinLayout(template)
    }

    private fun save(name: String, text: String) {
        val errors = library.save(name, text)
        if (errors.isEmpty()) {
            Toast.makeText(this, R.string.custom_saved, Toast.LENGTH_SHORT).show()
            return finish()
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.custom_not_saved)
            .setMessage(errors.joinToString("\n"))
            .setPositiveButton(R.string.close, null)
            .show()
    }

    companion object {
        const val EXTRA_NAME = "name"
        const val EXTRA_TEMPLATE = "template"
        private const val NO_TEMPLATE = -1
    }
}

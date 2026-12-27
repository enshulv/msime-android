/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.community

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import app.msime.android.theme.Ui
import com.google.android.material.button.MaterialButton

internal class CommunityStatus(context: Context) : LinearLayout(context) {
    private val notice = TextView(context)
    private val action: MaterialButton = Ui.button(context, "", true)

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        val side = Ui.dp(context, 16f)
        setPadding(side, 0, side, 0)
        notice.typeface = Ui.regular(context)
        notice.gravity = Gravity.CENTER
        notice.setPadding(0, side, 0, Ui.dp(context, 8f))
        addView(notice, LayoutParams(LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(action)
        say("", "") {}
    }

    fun say(text: String, button: String, pressed: () -> Unit) {
        notice.text = text
        notice.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
        action.text = button
        action.visibility = if (button.isEmpty()) View.GONE else View.VISIBLE
        action.setOnClickListener { pressed() }
    }
}

/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.util.TypedValue
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import app.msime.android.theme.Ui
import com.google.android.material.card.MaterialCardView

internal fun inner(card: MaterialCardView): LinearLayout = card.getChildAt(0) as LinearLayout

internal fun AppCompatActivity.note(parent: LinearLayout, message: String): View {
    val text = TextView(this)
    text.text = message
    text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
    text.setPadding(0, Ui.dp(this, 6f), 0, Ui.dp(this, 6f))
    parent.addView(text)
    return text
}

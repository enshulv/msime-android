/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Window

object WindowInsetsRules {
    fun makeTransparent(window: Window?) {
        try {
            val target = window ?: return
            target.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            target.decorView?.setBackgroundColor(Color.TRANSPARENT)
        } catch (ignored: Exception) {
        }
    }
}

/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.graphics.Color
import android.graphics.Region
import android.graphics.drawable.ColorDrawable
import android.inputmethodservice.InputMethodService
import android.view.View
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

    fun keepClearOfNavigationBar(root: View, minimumBottom: Int) {
        root.setOnApplyWindowInsetsListener { view, insets ->
            @Suppress("DEPRECATION")
            val navigationBar = insets.systemWindowInsetBottom
            view.setPadding(0, 0, 0, maxOf(minimumBottom, navigationBar))
            insets
        }
    }

    fun leaveChipRowToApp(out: InputMethodService.Insets, chip: View?, root: View?, menuOpen: Boolean) {
        if (chip == null || chip.visibility != View.VISIBLE || chip.height == 0 || root == null) return
        out.contentTopInsets += chip.height
        out.visibleTopInsets += chip.height
        val region = Region()
        region.set(0, if (menuOpen) 0 else chip.height, root.width, root.height)
        if (chip.width > 0) region.op(chip.left, 0, chip.right, chip.height, Region.Op.UNION)
        out.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_REGION
        out.touchableRegion.set(region)
    }
}

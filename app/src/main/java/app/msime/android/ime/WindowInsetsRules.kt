/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.inputmethodservice.InputMethodService
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout

object WindowInsetsRules {
    fun keepClearOfNavigationBar(root: View, minimumBottom: Int) {
        root.setOnApplyWindowInsetsListener { view, insets ->
            @Suppress("DEPRECATION")
            val navigationBar = insets.systemWindowInsetBottom
            view.setPadding(0, 0, 0, maxOf(minimumBottom, navigationBar))
            insets
        }
    }

    fun clearBackground(window: Window?) {
        try {
            val target = window ?: return
            target.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            target.decorView?.setBackgroundColor(Color.TRANSPARENT)
        } catch (ignored: Exception) {
        }
    }

    fun fillScreen(window: Window) {
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }

    fun prepareForTyping(window: Window?, input: View?) {
        clearBackground(window)
        if (window == null || input == null) return
        fillScreen(window)
        val area = window.findViewById<View>(android.R.id.inputArea) ?: return
        area.layoutParams = area.layoutParams.apply { height = ViewGroup.LayoutParams.MATCH_PARENT }
        input.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        )
    }

    fun reportKeyboard(out: InputMethodService.Insets, root: View?) {
        if (root?.isAttachedToWindow != true) return
        val at = IntArray(2)
        root.getLocationInWindow(at)
        out.contentTopInsets = at[1]
        out.visibleTopInsets = at[1]
        out.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_CONTENT
    }
}

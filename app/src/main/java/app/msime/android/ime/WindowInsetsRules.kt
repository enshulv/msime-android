/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.graphics.Color
import android.graphics.Rect
import android.graphics.Region
import android.graphics.drawable.ColorDrawable
import android.inputmethodservice.InputMethodService
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import app.msime.android.R
import app.msime.android.panels.PopupLayer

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
        val areas = touchableAreas(root)
        val keyboard = areas.first()
        out.contentTopInsets = keyboard.top
        out.visibleTopInsets = keyboard.top
        out.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_CONTENT
        if (areas.size == 1) return
        out.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_REGION
        out.touchableRegion.setEmpty()
        areas.forEach { out.touchableRegion.op(it, Region.Op.UNION) }
    }

    fun touchableAreas(root: View): List<Rect> {
        val whole = placeInWindow(root)
        val keyboard = Rect(whole).apply { top = placeInWindow(root.findViewById(R.id.one_handed_frame)).top }
        val popups: PopupLayer = root.findViewById(R.id.popup_overlay)
        if (popups.isMenuOpen) return listOf(keyboard, whole)
        val label: View = root.findViewById(R.id.preedit_chip)
        return if (label.visibility == View.VISIBLE) listOf(keyboard, placeInWindow(label)) else listOf(keyboard)
    }

    private fun placeInWindow(view: View): Rect {
        val at = IntArray(2)
        view.getLocationInWindow(at)
        return Rect(at[0], at[1], at[0] + view.width, at[1] + view.height)
    }
}

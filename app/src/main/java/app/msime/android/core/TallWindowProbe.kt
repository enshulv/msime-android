/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.core

import android.inputmethodservice.InputMethodService
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout

object TallWindowProbe {
    private const val TAG = "E2eInsets"

    fun configuration(step: String, window: Window?, orientation: Int) {
        Log.i(TAG, "config $step window=${window?.decorView?.height} turned=$orientation")
    }

    fun fill(window: Window?, input: View?) {
        if (window == null || input == null) return
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        val area = window.findViewById<View>(android.R.id.inputArea) ?: return
        area.layoutParams = area.layoutParams.apply { height = ViewGroup.LayoutParams.MATCH_PARENT }
        input.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        )
    }

    fun report(out: InputMethodService.Insets, window: Window?, input: View?) {
        if (window == null || input == null) return
        val at = IntArray(2)
        input.getLocationInWindow(at)
        out.contentTopInsets = at[1]
        out.visibleTopInsets = at[1]
        out.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_CONTENT
        val turned = input.resources.configuration.orientation
        Log.i(TAG, "compute top=${at[1]} view=${input.height} window=${window.decorView.height} turned=$turned")
    }
}

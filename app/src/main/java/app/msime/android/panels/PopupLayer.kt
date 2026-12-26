/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout

class PopupLayer @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    FrameLayout(context, attrs) {

    private var menu: View? = null

    val isMenuOpen: Boolean
        get() = menu != null

    fun openMenu(content: View, left: Int, top: Int, height: Int) {
        closeMenu()
        val outside = FrameLayout(context)
        outside.setOnClickListener { closeMenu() }
        content.isClickable = true
        val params = LayoutParams(LayoutParams.WRAP_CONTENT, height)
        params.leftMargin = left
        params.topMargin = top
        outside.addView(content, params)
        addView(outside, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        menu = outside
    }

    fun closeMenu(): Boolean {
        val open = menu ?: return false
        menu = null
        removeView(open)
        return true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        } else {
            setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), 0)
        }
    }
}

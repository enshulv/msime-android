/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.theme

import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity
import app.msime.android.R
import com.google.android.material.appbar.MaterialToolbar

internal fun AppCompatActivity.pageContent(title: String, onScroll: (() -> Unit)? = null): LinearLayout {
    val colors = Design.colors(this)
    val root = LinearLayout(this)
    root.orientation = LinearLayout.VERTICAL
    root.fitsSystemWindows = true
    root.setBackgroundColor(colors.bg)
    window.statusBarColor = colors.bg
    window.navigationBarColor = colors.bg
    val toolbar = MaterialToolbar(this)
    toolbar.title = title
    toolbar.setBackgroundColor(colors.bg)
    toolbar.elevation = 0f
    toolbar.setNavigationIcon(R.drawable.ic_design_arrow_back)
    toolbar.setNavigationOnClickListener { finish() }
    root.addView(toolbar)
    val content = LinearLayout(this)
    content.orientation = LinearLayout.VERTICAL
    val padding = Ui.dp(this, Design.PAGE_INSET_DP)
    content.setPadding(padding, 0, padding, Ui.dp(this, 44f))
    val scroll = ScrollView(this)
    scroll.isFillViewport = true
    scroll.clipToPadding = false
    scroll.isVerticalScrollBarEnabled = false
    val column = LinearLayout(this)
    column.orientation = LinearLayout.VERTICAL
    val heading = Ui.bigTitle(this, title)
    heading.isAccessibilityHeading = true
    heading.setPadding(padding, 0, padding, 0)
    column.addView(heading)
    column.addView(content)
    scroll.addView(column)
    fun showTitle() {
        val collapsed = scroll.scrollY > Ui.dp(this, 44f)
        toolbar.setTitleTextColor(if (collapsed) colors.onSurface else android.graphics.Color.TRANSPARENT)
        toolbar.setBackgroundColor(if (collapsed) colors.surfaceContainerHigh else colors.bg)
    }
    scroll.setOnScrollChangeListener { _, _, _, _, _ ->
        showTitle()
        onScroll?.invoke()
    }
    showTitle()
    root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    setContentView(root)
    return content
}

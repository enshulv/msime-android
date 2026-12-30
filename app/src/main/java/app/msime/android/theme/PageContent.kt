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

internal fun AppCompatActivity.pageContent(title: String): LinearLayout {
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
    content.setPadding(padding, Ui.dp(this, 8f), padding, Ui.dp(this, 44f))
    val scroll = ScrollView(this)
    scroll.isFillViewport = true
    scroll.clipToPadding = false
    scroll.isVerticalScrollBarEnabled = false
    scroll.addView(content)
    root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    setContentView(root)
    return content
}

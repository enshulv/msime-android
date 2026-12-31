/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import app.msime.android.theme.Design
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.Ui
import com.google.android.material.appbar.MaterialToolbar

abstract class SubPageActivity : AppCompatActivity() {
    protected open val showLargeTitle = false

    protected abstract fun content(): View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.applyToActivity(this)
        val colors = Design.colors(this)
        window.statusBarColor = colors.bg
        window.navigationBarColor = colors.bg
        val bar = MaterialToolbar(this)
        bar.title = title
        bar.setBackgroundColor(colors.bg)
        bar.elevation = 0f
        bar.setTitleTextAppearance(this, app.msime.android.R.style.TextAppearance_Msime_Toolbar)
        bar.setNavigationIcon(app.msime.android.R.drawable.ic_design_arrow_back)
        bar.setNavigationOnClickListener { finish() }
        val page = LinearLayout(this)
        page.orientation = LinearLayout.VERTICAL
        page.setBackgroundColor(colors.bg)
        page.fitsSystemWindows = true
        page.addView(bar)
        if (showLargeTitle && resources.configuration.screenHeightDp >= 600) {
            bar.setTitleTextColor(android.graphics.Color.TRANSPARENT)
            val heading = Ui.bigTitle(this, title.toString())
            val inset = Ui.dp(this, Design.PAGE_INSET_DP)
            heading.setPadding(inset, 0, inset, 0)
            heading.isAccessibilityHeading = true
            page.addView(heading)
        }
        page.addView(content(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(page)
    }
}

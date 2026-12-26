/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import app.msime.android.theme.ThemeManager
import com.google.android.material.appbar.MaterialToolbar

abstract class SubPageActivity : AppCompatActivity() {
    protected abstract fun content(): View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.applyToActivity(this)
        val bar = MaterialToolbar(this)
        bar.title = title
        bar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
        bar.setNavigationOnClickListener { finish() }
        val page = LinearLayout(this)
        page.orientation = LinearLayout.VERTICAL
        page.fitsSystemWindows = true
        page.addView(bar)
        page.addView(content(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(page)
    }
}

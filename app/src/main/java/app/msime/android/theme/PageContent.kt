/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.theme

import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.appbar.MaterialToolbar

internal fun AppCompatActivity.pageContent(title: String): LinearLayout {
    val root = LinearLayout(this)
    root.orientation = LinearLayout.VERTICAL
    root.fitsSystemWindows = true
    val toolbar = MaterialToolbar(this)
    toolbar.title = title
    toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
    toolbar.setNavigationOnClickListener { finish() }
    root.addView(toolbar)
    val content = LinearLayout(this)
    content.orientation = LinearLayout.VERTICAL
    val padding = Ui.dp(this, 16f)
    content.setPadding(padding, padding, padding, padding)
    val scroll = ScrollView(this)
    scroll.addView(content)
    root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    setContentView(root)
    return content
}

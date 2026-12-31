/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.app.Activity
import android.view.View
import android.widget.LinearLayout
import app.msime.android.theme.Ui

internal class UpgradeNotices(private val activity: Activity, private val decorate: (View) -> Unit) {
    val top = column()
    val bottom = column()
    private val lookAgain = Runnable { refresh() }

    fun refresh() {
        stop()
        top.removeAllViews()
        ReleasedNoticeCard(activity, lookAgain).addTo(top)
        bottom.removeAllViews()
        val card = Ui.card(activity)
        val rows = card.getChildAt(0) as LinearLayout
        SingleEditionGuide(activity, ::refresh).addTo(rows)
        if (rows.childCount > 0) bottom.addView(card)
        decorate(top)
        decorate(bottom)
    }

    fun stop() {
        top.removeCallbacks(lookAgain)
    }

    private fun column() = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
}

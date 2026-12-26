/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.app.Activity
import android.content.Intent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import app.msime.android.R
import app.msime.android.settings.ReleasedGapSource
import app.msime.android.settings.ReleasedGaps
import app.msime.android.settings.closeReleasedNotice
import app.msime.android.settings.releasedNoticeClosed
import app.msime.android.settings.upgradeRecords
import app.msime.android.theme.Ui

private const val NAMED = 3
private const val LOOK_AGAIN_MILLIS = 500L

internal class ReleasedNoticeCard(private val activity: Activity, private val changed: Runnable) {
    private val records = upgradeRecords(activity)

    fun addTo(rows: LinearLayout) {
        rows.removeCallbacks(changed)
        if (records.releasedNoticeClosed()) return
        val source = activity.applicationContext as? ReleasedGapSource ?: return
        when (val gaps = source.releasedGaps(activity)) {
            ReleasedGaps.Pending -> rows.postDelayed(changed, LOOK_AGAIN_MILLIS)

            is ReleasedGaps.Known ->
                if (gaps.names.isNotEmpty() || gaps.notes.isNotEmpty()) rows.addView(card(gaps.names, gaps.notes))
        }
    }

    private fun card(names: List<String>, notes: List<String>): View {
        val card = Ui.card(activity)
        val column = card.getChildAt(0) as LinearLayout
        val named = names.take(NAMED).joinToString(activity.getString(R.string.released_notice_separator))
        val all = if (names.size > NAMED) {
            activity.getString(R.string.released_notice_more, named, names.size)
        } else {
            named
        }
        val text = TextView(activity)
        val missing = activity.getString(R.string.released_notice, all).takeIf { names.isNotEmpty() }
        text.text = (listOfNotNull(missing) + notes).joinToString("\n")
        val side = Ui.dp(activity, 8f)
        text.setPadding(side, side, side, 0)
        column.addView(text)
        val close = Ui.button(activity, activity.getString(R.string.released_notice_close), false)
        close.setOnClickListener {
            records.closeReleasedNotice()
            changed.run()
        }
        column.addView(close)
        card.setOnClickListener {
            activity.startActivity(Intent(IMPORT_RELEASED_DATA).setPackage(activity.packageName))
        }
        return card
    }
}

/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import app.msime.android.R
import app.msime.android.data.statistics.CharCounts
import app.msime.android.data.statistics.Retention
import app.msime.android.data.statistics.Snapshot
import app.msime.android.data.statistics.StatisticsStore
import app.msime.android.data.statistics.StatisticsSummary
import app.msime.android.data.statistics.carryOverLegacyCounts
import app.msime.android.data.statistics.speed
import app.msime.android.data.statistics.summarize
import app.msime.android.data.statisticsExecutor
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.choose
import app.msime.android.settings.read
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.Ui
import app.msime.android.theme.pageContent
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.time.LocalDate
import kotlin.math.roundToInt

private const val CARD_EDGE_DP = 16f

class StatisticsActivity : AppCompatActivity() {
    private lateinit var settings: SettingsStore
    private lateinit var store: StatisticsStore
    private lateinit var switch: CompoundButton
    private lateinit var body: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.applyToActivity(this)
        super.onCreate(savedInstanceState)
        settings = SettingsStore(this)
        store = StatisticsStore(this)
        val content = pageContent(getString(R.string.design_page_stats))
        val card = Ui.card(this)
        switch = Ui.switchView(this)
        switch.isChecked = enabled()
        switch.setOnCheckedChangeListener { _, checked ->
            if (checked != enabled()) {
                settings.setBool(SettingKeys.StatisticsEnabled.STORAGE, checked)
                reload()
            }
        }
        val row = Ui.row(
            this,
            0,
            getString(R.string.statistics_switch),
            getString(R.string.statistics_explanation),
            switch
        ) { switch.toggle() }
        inner(card).addView(row)
        content.addView(card)
        body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        content.addView(body)
    }

    override fun onStart() {
        super.onStart()
        reload()
    }

    private fun enabled(): Boolean = settings.read(SettingKeys.StatisticsEnabled)

    private fun reload(change: () -> Unit = {}) {
        statisticsExecutor.execute {
            change()
            carryOverLegacyCounts(settings, store)
            val snapshot = store.read()
            runOnUiThread { if (!isDestroyed) render(snapshot) }
        }
    }

    private fun render(snapshot: Snapshot) {
        body.removeAllViews()
        switch.isChecked = enabled()
        val today = LocalDate.now()
        val summary = summarize(snapshot.days, today)
        val hasData = summary.recordedDays > 0 || snapshot.carriedOver != null
        if (!enabled() && !hasData) return
        if (!enabled()) note(body, getString(R.string.statistics_off))
        if (!hasData) note(body, getString(R.string.statistics_empty))
        if (summary.recordedDays > 0) renderViews(snapshot, summary, today)
        snapshot.carriedOver?.let {
            note(body, getString(R.string.statistics_carried_over, it.chars, it.keyPresses))
            note(body, getString(R.string.statistics_kept_from_before))
            note(body, getString(R.string.statistics_totals_since))
        }
        renderCleanup(hasData)
    }

    private fun renderViews(snapshot: Snapshot, summary: StatisticsSummary, today: LocalDate) {
        val numbers = section(R.string.statistics_overview)
        metric(numbers, getString(R.string.statistics_today), chars(summary.today.total))
        metric(numbers, getString(R.string.statistics_total), chars(summary.total.total))
        metric(numbers, getString(R.string.statistics_days), days(summary.recordedDays))
        metric(numbers, getString(R.string.statistics_daily_average), chars(summary.dailyAverage.roundToInt()))
        metric(numbers, getString(R.string.statistics_streak), days(summary.currentStreak))
        metric(numbers, getString(R.string.statistics_longest), days(summary.longestStreak))
        metric(numbers, getString(R.string.statistics_first_choice), formatRate(summary.firstChoiceRate))
        metric(numbers, getString(R.string.statistics_total_time), formatDuration(resources, summary.activeMillis))
        metric(numbers, getString(R.string.statistics_key_presses), times(summary.keyPresses))
        metric(numbers, getString(R.string.statistics_selections), times(summary.selections))

        val speeds = section(R.string.statistics_speed)
        metric(speeds, getString(R.string.statistics_today_speed), formatSpeed(resources, summary.todaySpeed))
        metric(speeds, getString(R.string.statistics_average_speed), formatSpeed(resources, summary.averageSpeed))
        val fastest = summary.fastest?.let { onDate(formatSpeed(resources, it.speed), it.date) } ?: "–"
        metric(speeds, getString(R.string.statistics_fastest), fastest)
        val peak = summary.peak?.let { onDate(chars(it.chars), it.date) } ?: "–"
        metric(speeds, getString(R.string.statistics_peak), peak)

        val calendar = chartSection(R.string.statistics_calendar)
        val picked = TextView(this)
        picked.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        picked.setPadding(0, Ui.dp(this, 10f), 0, 0)
        picked.visibility = View.GONE
        val scroll = HorizontalScrollView(this)
        scroll.addView(
            HeatCalendarView(this, heatCalendar(snapshot.days, today)) {
                picked.text = getString(R.string.statistics_picked, it.date.toString(), it.chars)
                picked.visibility = View.VISIBLE
            }
        )
        calendar.addView(scroll)
        calendar.addView(picked)
        scroll.post { scroll.fullScroll(HorizontalScrollView.FOCUS_RIGHT) }

        val hours = chartSection(R.string.statistics_hours)
        hours.addView(
            HourBarsView(this, hoursOf(snapshot.hours, today)),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 120f))
        )

        renderShares(summary.total)

        val recent = section(R.string.statistics_recent)
        for (day in recentDays(snapshot.days, today)) {
            metric(
                recent,
                day.date.toString(),
                "${chars(day.chars.total)} · ${formatDuration(resources, day.activeMillis)} · " +
                    formatSpeed(resources, speed(day.chars, day.activeMillis))
            )
        }
    }

    private fun chars(count: Number): String = getString(R.string.statistics_chars, count.toLong())

    private fun times(count: Long): String = getString(R.string.statistics_times, count)

    private fun days(count: Number): String = getString(R.string.statistics_day_count, count.toLong())

    private fun onDate(value: String, date: Any): String =
        getString(R.string.statistics_on_date, value, date.toString())

    private fun renderShares(total: CharCounts) {
        val shares = section(R.string.statistics_shares)
        val classes = listOf(
            getString(R.string.statistics_chinese) to total.chinese,
            getString(R.string.statistics_latin) to total.latin,
            getString(R.string.statistics_digit) to total.digit,
            getString(R.string.statistics_punctuation) to total.punctuation,
            getString(R.string.statistics_other) to total.other
        )
        for ((name, count) in classes) {
            val rate = if (total.total == 0) null else count.toDouble() / total.total
            metric(shares, name, "${chars(count)} · ${formatRate(rate)}")
        }
    }

    private fun renderCleanup(hasData: Boolean) {
        val cleanup = section(R.string.statistics_cleanup)
        val names = resources.getStringArray(R.array.statistics_retention_names)
        fun chosen() = Retention.of(settings.choose(SettingKeys.StatisticsRetention))
        lateinit var value: TextView
        value = Ui.valueRow(cleanup, this, getString(R.string.statistics_retention), names[chosen().ordinal]) {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.statistics_retention)
                .setSingleChoiceItems(names, chosen().ordinal) { dialog, which ->
                    settings.setString(SettingKeys.StatisticsRetention.STORAGE, Retention.entries[which].stored)
                    value.text = names[which]
                    dialog.dismiss()
                }
                .show()
        }
        note(cleanup, getString(R.string.statistics_retention_note))
        if (!hasData) return
        val clear = Ui.button(this, getString(R.string.statistics_clear), true)
        clear.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.statistics_clear)
                .setMessage(R.string.statistics_clear_warning)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    reload {
                        store.clear()
                        settings.clearStats()
                    }
                }
                .show()
        }
        val clearParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        val edge = Ui.dp(this, CARD_EDGE_DP)
        clearParams.gravity = Gravity.END
        clearParams.setMargins(edge, Ui.dp(this, 4f), edge, Ui.dp(this, 12f))
        cleanup.addView(clear, clearParams)
    }

    private fun section(title: Int): LinearLayout {
        body.addView(Ui.sectionHeader(this, getString(title)))
        val card = Ui.card(this)
        body.addView(card)
        return inner(card)
    }

    private fun chartSection(title: Int): LinearLayout = section(title).also {
        val edge = Ui.dp(this, CARD_EDGE_DP)
        it.setPadding(edge, edge, edge, edge)
    }

    private fun metric(parent: LinearLayout, name: String, value: String) {
        val text = TextView(this)
        text.text = value
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        parent.addView(Ui.row(this, 0, name, null, text, null))
    }
}

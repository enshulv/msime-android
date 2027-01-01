/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings.ui

import android.content.Context
import app.msime.android.R
import app.msime.android.settings.SettingCatalog
import app.msime.android.settings.SettingControl
import app.msime.android.settings.SettingEntry
import app.msime.android.settings.SettingKeys
import kotlin.math.abs

private const val SHORTEST_HEIGHT_PERCENT = 25
private const val SHORTER_THAN_AUTOMATIC = 5
private const val TALLEST_OVER_AUTOMATIC_PERCENT = 130
private const val WIDEST_COLUMN_INSET = 5L
private const val WIDEST_ROW_INSET = 7L
private const val TALLEST_CANDIDATE_BAR = 150L

object SettingSliders {
    private val keys = setOf(
        SettingKeys.AppearanceFontSize.KEY,
        SettingKeys.AndroidKeySize.KEY,
        SettingKeys.AndroidKeyLetterSize.KEY,
        SettingKeys.AndroidKeyLabelSize.KEY,
        SettingKeys.AndroidKeyHMargin.KEY,
        SettingKeys.AndroidKeyVMargin.KEY,
        SettingKeys.AndroidKeyRadius.KEY,
        SettingKeys.AndroidKeyboardHeightPercent.KEY,
        SettingKeys.AndroidKeyboardBottomLift.KEY,
        SettingKeys.AndroidCandidateBarHeight.KEY,
        SettingKeys.AndroidSoundVolume.KEY,
        SettingKeys.AndroidVibrateAmplitude.KEY,
        SettingKeys.AndroidVibrateMs.KEY,
        SettingKeys.AndroidVibrateLongMs.KEY,
        SettingKeys.AndroidLongPressDelay.KEY
    )

    private val resizingThePreview = setOf(
        SettingKeys.AppearanceFontSize.KEY,
        SettingKeys.AndroidKeyboardHeightPercent.KEY,
        SettingKeys.AndroidKeyboardBottomLift.KEY,
        SettingKeys.AndroidCandidateBarHeight.KEY
    )

    private val followingTheSystem = setOf(
        SettingKeys.AndroidSoundVolume.KEY,
        SettingKeys.AndroidVibrateAmplitude.KEY,
        SettingKeys.AndroidVibrateMs.KEY,
        SettingKeys.AndroidVibrateLongMs.KEY
    )

    fun tries(entry: SettingEntry): Boolean = entry.key in followingTheSystem

    fun covers(entry: SettingEntry): Boolean = entry.key in keys

    fun names(entry: SettingEntry): ScaleNames = when (entry.key) {
        SettingKeys.AndroidSoundVolume.KEY, SettingKeys.AndroidVibrateAmplitude.KEY ->
            ScaleNames(R.string.slider_follow_system, null, R.string.slider_end_large)

        SettingKeys.AndroidVibrateMs.KEY, SettingKeys.AndroidVibrateLongMs.KEY ->
            ScaleNames(R.string.slider_follow_system, null, R.string.slider_end_long)

        SettingKeys.AndroidKeyboardBottomLift.KEY ->
            ScaleNames(R.string.slider_end_none, null, R.string.slider_end_large)

        SettingKeys.AndroidLongPressDelay.KEY ->
            ScaleNames(R.string.slider_end_short, R.string.slider_middle, R.string.slider_end_long)

        else -> ScaleNames(R.string.slider_end_small, R.string.slider_middle, R.string.slider_end_large)
    }

    fun scale(entry: SettingEntry, control: SettingControl.Range, automaticHeight: () -> Int): SliderScale {
        if (entry.key in followingTheSystem || entry.key == SettingKeys.AndroidKeyboardBottomLift.KEY) {
            return SliderScale(control.min, control.default, control.max, control.step.toLong(), start = 0)
        }
        if (entry.key != SettingKeys.AndroidKeyboardHeightPercent.KEY) {
            val high = when (entry.key) {
                SettingKeys.AndroidKeyHMargin.KEY -> WIDEST_COLUMN_INSET
                SettingKeys.AndroidKeyVMargin.KEY -> WIDEST_ROW_INSET
                SettingKeys.AndroidCandidateBarHeight.KEY -> TALLEST_CANDIDATE_BAR
                else -> control.max
            }
            return SliderScale(control.min, control.default, high, control.step.toLong())
        }
        val automatic = automaticHeight().toLong().coerceIn(1, control.max)
        val shortest = minOf(SHORTEST_HEIGHT_PERCENT.toLong(), automatic - SHORTER_THAN_AUTOMATIC).coerceAtLeast(1)
        val tallest = minOf(control.max, (automatic * TALLEST_OVER_AUTOMATIC_PERCENT + 50) / 100)
        return SliderScale(shortest, automatic, tallest, control.step.toLong(), neutral = control.default)
    }

    fun heightRange(automaticHeight: () -> Int): IntRange {
        val entry = SettingCatalog.entries.first { it.key == SettingKeys.AndroidKeyboardHeightPercent.KEY }
        val scale = scale(entry, entry.control as SettingControl.Range, automaticHeight)
        return scale.valueAt(0).toInt()..scale.valueAt(SliderScale.MAX).toInt()
    }

    fun tallestPreview(automaticHeight: () -> Int): Map<String, Int> = SettingCatalog.entries
        .filter { it.key in resizingThePreview }
        .associate {
            val control = it.control as SettingControl.Range
            it.storage to scale(it, control, automaticHeight).valueAt(SliderScale.MAX).toInt()
        }

    fun words(
        context: Context,
        entry: SettingEntry,
        control: SettingControl.Range,
        value: Long,
        automaticHeight: () -> Int
    ): String {
        val number = value.toInt()
        val side = value.compareTo(control.default)
        fun pick(smaller: Int, usual: Int, larger: Int) = if (side < 0) {
            smaller
        } else if (side > 0) {
            larger
        } else {
            usual
        }
        if (entry.key in followingTheSystem && side == 0) return context.getString(R.string.slider_follow_system)
        return when (entry.key) {
            SettingKeys.AndroidKeyHMargin.KEY, SettingKeys.AndroidKeyVMargin.KEY -> context.getString(
                pick(R.string.slider_gap_narrower, R.string.slider_gap_usual, R.string.slider_gap_wider),
                abs(number) * 2
            )

            SettingKeys.AndroidKeyRadius.KEY -> context.getString(
                pick(R.string.slider_radius_squarer, R.string.slider_radius_usual, R.string.slider_radius_rounder),
                number
            )

            SettingKeys.AppearanceFontSize.KEY -> context.getString(
                pick(R.string.slider_text_smaller, R.string.slider_text_usual, R.string.slider_text_larger),
                number
            )

            SettingKeys.AndroidCandidateBarHeight.KEY -> context.getString(
                pick(R.string.slider_bar_shorter, R.string.slider_bar_usual, R.string.slider_bar_taller),
                number
            )

            SettingKeys.AndroidKeySize.KEY,
            SettingKeys.AndroidKeyLetterSize.KEY,
            SettingKeys.AndroidKeyLabelSize.KEY -> context.getString(
                pick(R.string.slider_size_smaller, R.string.slider_size_usual, R.string.slider_size_larger),
                number
            )

            SettingKeys.AndroidSoundVolume.KEY -> context.getString(R.string.slider_volume, number)

            SettingKeys.AndroidVibrateAmplitude.KEY -> context.getString(R.string.slider_strength, number)

            SettingKeys.AndroidVibrateMs.KEY, SettingKeys.AndroidVibrateLongMs.KEY ->
                context.getString(R.string.slider_milliseconds, number)

            SettingKeys.AndroidKeyboardBottomLift.KEY -> if (side == 0) {
                context.getString(R.string.slider_lift_none)
            } else {
                context.getString(R.string.slider_lift, number)
            }

            SettingKeys.AndroidLongPressDelay.KEY -> context.getString(
                pick(R.string.slider_delay_shorter, R.string.slider_delay_usual, R.string.slider_delay_longer),
                number
            )

            else -> context.getString(
                when {
                    side == 0 -> R.string.slider_height_automatic
                    number < automaticHeight() -> R.string.slider_height_shorter
                    number > automaticHeight() -> R.string.slider_height_taller
                    else -> R.string.slider_height_same
                },
                number
            )
        }
    }
}

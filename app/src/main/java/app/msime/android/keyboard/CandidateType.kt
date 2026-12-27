/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.content.res.Resources
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.util.TypedValue

internal fun Resources.smallTextSize(value: Float): Float = minOf(
    TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, displayMetrics),
    value * displayMetrics.density
)

private const val DEEPEST_LATIN = "g"
private const val DEEPEST_OTHER = "，"
private const val TALLEST_READING = "l"

internal fun deepestReference(label: String): String =
    if (label.any { it in 'a'..'z' || it in 'A'..'Z' }) DEEPEST_LATIN else DEEPEST_OTHER

internal fun Paint.sizeAboveReading(
    reference: String,
    regular: Typeface,
    center: Float,
    reading: Paint,
    readingBaseline: Float,
    gap: Float,
    floor: Float
): Float {
    if (textSize <= floor) return textSize
    val drawn = typeface
    typeface = regular
    val below = ink(reference, this).bottom - (fontMetrics.ascent + fontMetrics.descent) / 2f
    typeface = drawn
    val limit = readingBaseline + ink(TALLEST_READING, reading).top - gap
    if (center + below <= limit) return textSize
    return maxOf(floor, textSize * (limit - center) / below)
}

private fun ink(text: String, paint: Paint): Rect = Rect().also { paint.getTextBounds(text, 0, text.length, it) }

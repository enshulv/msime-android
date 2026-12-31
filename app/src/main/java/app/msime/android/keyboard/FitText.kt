/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Paint

private const val ELLIPSIS = "…"

internal fun Paint.fit(text: String, maxWidth: Float, minSize: Float): String {
    val width = measureText(text)
    if (width <= maxWidth) return text
    textSize = maxOf(minOf(minSize, textSize), textSize * maxWidth / width)
    if (measureText(text) <= maxWidth) return text
    val points = text.codePoints().toArray()
    var low = 0
    var high = points.size - 1
    while (low < high) {
        val kept = (low + high + 1) / 2
        if (measureText(elided(points, kept)) <= maxWidth) low = kept else high = kept - 1
    }
    return elided(points, low)
}

private val leadingCode = Regex("^\\([A-Za-z]{1,2}\\) (?=.)")

internal fun String.withoutCode(): String = replaceFirst(leadingCode, "")

private fun elided(points: IntArray, kept: Int): String {
    val head = (kept + 1) / 2
    val tail = kept - head
    return String(points, 0, head) + ELLIPSIS + String(points, points.size - tail, tail)
}

internal fun Paint.keepingTail(text: String, maxWidth: Float): String {
    if (measureText(text) <= maxWidth) return text
    return ELLIPSIS + text.substring(tailStart(text, maxWidth - measureText(ELLIPSIS)))
}

internal fun Paint.tailStart(text: String, maxWidth: Float): Int {
    var start = text.length
    while (start > 0) {
        val previous = text.offsetByCodePoints(start, -1)
        if (measureText(text, previous, text.length) > maxWidth) break
        start = previous
    }
    return start
}

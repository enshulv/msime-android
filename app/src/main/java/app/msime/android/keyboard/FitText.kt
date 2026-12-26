/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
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
    var end = breakText(text, true, maxOf(0f, maxWidth - measureText(ELLIPSIS)), null)
    if (end > 0 && text[end - 1].isHighSurrogate()) end--
    return text.substring(0, end) + ELLIPSIS
}

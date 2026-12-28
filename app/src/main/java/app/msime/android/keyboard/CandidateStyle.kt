/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

private const val DEFAULT_SIZE_SP = 20f

data class CandidateStyle(
    val fontSizeSp: Int = DEFAULT_SIZE_SP.toInt(),
    val textColor: Int? = null,
    val firstTextColor: Int? = null,
    val firstBackground: Boolean = false,
    val swipePaging: Boolean = true
) {
    val textSizeSp: Float
        get() = scaledSp(DEFAULT_SIZE_SP)

    fun scaledSp(atDefaultSize: Float): Float = atDefaultSize * fontSizeSp / DEFAULT_SIZE_SP

    fun textColor(chosen: Boolean, theme: Int): Int = (if (chosen) firstTextColor else null) ?: textColor ?: theme
}

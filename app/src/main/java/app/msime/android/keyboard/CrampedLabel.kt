/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

fun crampedLabelLift(keyHeight: Float, lowerDescent: Float, lowerBaseline: Float): Float =
    maxOf(0f, lowerBaseline + lowerDescent - keyHeight / 2f)

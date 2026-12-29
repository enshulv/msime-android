/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.R
import app.msime.android.core.MsimeEngine

fun modeName(mode: Int): Int = when (mode) {
    MsimeEngine.MODE_CHINESE -> R.string.mode_chinese
    MsimeEngine.MODE_JAPANESE -> R.string.mode_japanese
    else -> R.string.mode_english
}

fun languageBadge(mode: Int): String = when (mode) {
    MsimeEngine.MODE_CHINESE -> "中"
    MsimeEngine.MODE_JAPANESE -> "日"
    else -> "En"
}

fun spaceLabel(mode: Int): String = when (mode) {
    MsimeEngine.MODE_CHINESE -> "拼音"
    MsimeEngine.MODE_JAPANESE -> "日本語"
    else -> "English"
}

/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.core.MsimeEngine
import app.msime.android.keyboard.KeyboardView

fun KeyboardView.showLanguage(mode: Int, space: String = spaceLabel(mode)) = setLanguage(
    space,
    languageBadge(mode),
    mode == MsimeEngine.MODE_CHINESE,
    otherLanguageBadge(mode)
)

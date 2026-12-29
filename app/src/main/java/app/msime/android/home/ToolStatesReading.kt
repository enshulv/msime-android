/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import app.msime.android.keyboard.OneHanded
import app.msime.android.panels.ToolStates
import app.msime.android.settings.ToolbarSettings

fun ToolbarSettings.toolStates() = ToolStates(
    traditional = traditional(),
    chinesePunctuation = chinesePunctuation(),
    fullWidth = fullWidth(),
    oneHanded = OneHanded.of(oneHanded())
)

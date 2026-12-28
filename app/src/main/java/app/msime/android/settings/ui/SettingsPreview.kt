/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings.ui

import android.view.View

interface SettingsPreview {
    fun show(pending: Map<String, Int>)

    fun reserve(tallest: Map<String, Int>)

    fun automaticHeightPercent(): Int

    fun tryOut(key: String, from: View)
}

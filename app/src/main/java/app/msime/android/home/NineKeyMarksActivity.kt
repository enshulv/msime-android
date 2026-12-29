/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.view.View
import android.widget.ScrollView
import app.msime.android.settings.NineKeyMarks
import app.msime.android.settings.SettingsStore

class NineKeyMarksActivity : SubPageActivity() {
    override fun content(): View {
        val editor = NineKeyMarksEditorView(this, NineKeyMarks(SettingsStore(this)))
        return ScrollView(this).apply { addView(editor) }
    }
}

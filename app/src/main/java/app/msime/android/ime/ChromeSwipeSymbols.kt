/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.View
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.typesPinyinLetters
import app.msime.android.keyboard.KeyboardView
import app.msime.android.keyboard.SwipeTable
import app.msime.android.settings.PunctuationLock
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.ToolbarSettings
import app.msime.android.settings.read

fun SettingsStore.showsChinesePunctuation(): Boolean =
    PunctuationLock.of(this).chinese(read(SettingKeys.AndroidChinesePunctuation))

private const val FACED_MARKS = ",.?![]/~"

class ChromeSwipeSymbols(
    private val settings: SettingsStore,
    private val engine: () -> MsimeEngine,
    private val host: KeyboardChrome.Host
) {
    private var keyboard: KeyboardView? = null
    private var swipeApplies = false
    private var chineseKeys = false
    private var literalField = false

    fun attach(root: View) {
        keyboard = root.findViewById(R.id.keyboard_view)
    }

    fun applyFor(keyboardType: Int, mode: Int, literalField: Boolean = false) {
        this.literalField = literalField
        val pinyin = settings.chosenScheme()?.engine?.typesPinyinLetters == true
        chineseKeys = mode == MsimeEngine.MODE_CHINESE
        apply(keyboardType == SettingsStore.KEYBOARD_26 && chineseKeys && pinyin)
    }

    fun refresh() = apply(swipeApplies)

    private fun apply(pinyinLetters: Boolean) {
        swipeApplies = pinyinLetters
        val table = if (pinyinLetters) ToolbarSettings(settings).pinyinSwipeSymbols() else emptyMap()
        keyboard?.setSwipeSymbols(
            SwipeTable(table),
            chineseKeys && settings.showsChinesePunctuation(),
            chineseKeys && settings.read(SettingKeys.AndroidFullWidth)
        )
        showMarks()
    }

    private fun showMarks() {
        val faces = if (host.ready()) {
            FACED_MARKS.associateWith { key -> typedMark(literalField, key) { engine().punctuation(it) } }
        } else {
            emptyMap()
        }
        keyboard?.setMarkFaces(faces, literalField)
    }
}

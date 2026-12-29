/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import android.view.inputmethod.InputMethodManager
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.keyboard.KeyPopup
import app.msime.android.keyboard.KeyboardView

fun KeyboardView.showLanguage(mode: Int, space: SpaceName = SpaceName(spaceLabel(mode))) = setLanguage(
    space.full,
    languageBadge(mode),
    mode == MsimeEngine.MODE_CHINESE,
    otherLanguageBadge(mode),
    space.short
)

fun languageMenu(context: Context, choose: (Int) -> Unit): List<KeyPopup.MenuItem> {
    val languages = listOf(
        R.string.language_chinese to MsimeEngine.MODE_CHINESE,
        R.string.language_japanese to MsimeEngine.MODE_JAPANESE,
        R.string.language_english to MsimeEngine.MODE_ENGLISH
    ).map { (name, mode) -> KeyPopup.MenuItem(context.getString(name)) { choose(mode) } }
    val other = KeyPopup.MenuItem(context.getString(R.string.language_other_keyboard)) {
        context.getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
    }
    return languages + other
}

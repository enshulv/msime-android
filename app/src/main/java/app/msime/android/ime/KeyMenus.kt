/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.View
import app.msime.android.R
import app.msime.android.keyboard.KeyPopup
import app.msime.android.keyboard.KeyboardView
import app.msime.android.keyboard.PunctuationMarks

class KeyMenus(
    private val popup: () -> KeyPopup?,
    private val anchor: () -> View?,
    private val actions: Actions,
    private val text: (Int) -> String
) {
    class Actions(
        val chinese: () -> Boolean,
        val toggleLanguage: () -> Unit,
        val clipboard: () -> Unit,
        val emoji: () -> Unit,
        val symbols: () -> Unit,
        val hide: () -> Unit,
        val settings: () -> Unit,
        val dictionary: () -> Unit,
        val punctuate: (Char) -> Unit,
        val japanese: () -> Boolean
    )

    fun space() = show(
        KeyPopup.MenuItem(
            text(if (actions.chinese()) R.string.menu_to_english else R.string.menu_to_chinese),
            actions.toggleLanguage
        ),
        KeyPopup.MenuItem(text(R.string.menu_clipboard), actions.clipboard),
        KeyPopup.MenuItem(text(R.string.menu_emoji), actions.emoji),
        KeyPopup.MenuItem(text(R.string.menu_symbols), actions.symbols),
        KeyPopup.MenuItem(text(R.string.menu_hide), actions.hide),
        KeyPopup.MenuItem(text(R.string.menu_settings), actions.settings)
    )

    fun punctuation() = unlessJapanese(
        KeyPopup.MenuItem(text(R.string.menu_emoji), actions.emoji),
        KeyPopup.MenuItem(text(R.string.menu_symbols), actions.symbols),
        KeyPopup.MenuItem(text(R.string.menu_clipboard), actions.clipboard),
        KeyPopup.MenuItem(text(R.string.menu_phrases), actions.dictionary)
    )

    fun symbols() {
        val entries = arrayOf(
            KeyPopup.MenuItem(text(R.string.menu_symbols), actions.symbols),
            KeyPopup.MenuItem(text(R.string.menu_emoji), actions.emoji),
            KeyPopup.MenuItem(text(R.string.menu_clipboard), actions.clipboard)
        )
        if (actions.japanese()) return unlessJapanese(*entries)
        val chinese = (anchor() as? KeyboardView)?.showsChineseMarks == true
        val marks = PunctuationMarks.BUBBLE.map { mark ->
            KeyPopup.MenuItem(PunctuationMarks.face(mark, chinese)) { actions.punctuate(mark) }
        }
        show(marks + entries, BUBBLE_COLUMNS)
    }

    private fun unlessJapanese(vararg items: KeyPopup.MenuItem) {
        if (!actions.japanese()) return show(*items)
        val typed = anchor() as? KeyboardView
        val marks = JAPANESE_MARKS.map { (face, mark) ->
            KeyPopup.MenuItem(typed?.markFace(mark) ?: face) { actions.punctuate(mark) }
        }
        show(*marks.toTypedArray())
    }

    fun languages(items: List<KeyPopup.MenuItem>) = show(*items.toTypedArray())

    private fun show(vararg items: KeyPopup.MenuItem) = show(items.asList(), 1)

    private fun show(items: List<KeyPopup.MenuItem>, columns: Int) {
        val target = popup() ?: return
        val view = anchor() ?: return
        target.showMenu(view, ArrayList(items), columns)
    }

    private companion object {
        const val BUBBLE_COLUMNS = 7
        val JAPANESE_MARKS = listOf("？" to '?', "！" to '!', "「" to '[', "」" to ']', "・" to '/', "〜" to '~')
    }
}

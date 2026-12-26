/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.core.MsimeEngine
import app.msime.android.engine.activeMode
import app.msime.android.engine.enter
import app.msime.android.engine.finishComposition
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.settings.SettingsStore

private const val AMOUNT_KEY = '$'
private const val SYLLABLE_BOUNDARY = "'"
private const val LONG_VOWEL = "-"

class InputController(
    private val engine: () -> MsimeEngine,
    private val editor: EditorGateway,
    private val languages: LanguageState,
    private val settings: SettingsStore,
    private val records: ServiceRecords,
    private val host: Host
) {
    interface Host {
        fun refresh()

        fun showShift(active: Boolean)

        fun turnCandidatePage(right: Boolean)
    }

    var shiftOnce = false
        private set

    private val smartPunctuation = SmartPunctuation()
    private val composer = Composer(
        { engine().composing() },
        { engine().preedit() },
        { engine().finishComposition() },
        { engine().commitRaw() }
    )

    fun disarm() = smartPunctuation.disarm()

    fun selectionChanged(start: Int, end: Int) = smartPunctuation.onSelectionChanged(start, end)

    fun toggleShift() {
        shiftOnce = !shiftOnce
        host.showShift(shiftOnce)
    }

    fun letter(letter: Char) {
        records.letterKey()
        var typed = letter
        if (shiftOnce) {
            typed = typed.uppercaseChar()
            if (!settings.keepUppercase()) {
                shiftOnce = false
                host.showShift(false)
            }
        }
        if (languages.direct) {
            commit(typed.toString())
        } else {
            take(engine().inputLetterAsTyped(typed))
        }
    }

    fun zhuyin(code: Char) = take(engine().inputLetter(code))

    fun code(char: Char) {
        val result = if (char.isDigit()) engine().inputDigit(char) else engine().inputLetter(char)
        when {
            result.accepted -> take(result)
            holdsOnlyAModeGuide() -> Unit
            char.isDigit() -> commit(char.toString())
            char != AMOUNT_KEY -> punctuation(char)
        }
    }

    private fun holdsOnlyAModeGuide() = engine().activeMode() != null && engine().raw().length == 1

    fun digit(digit: Char, action: Int) {
        val swipedUp = action == KeyboardLayouts.ACTION_SWIPE_UP
        when {
            digit == '0' -> if (swipedUp) commit("0") else space()
            swipedUp -> commit(digit.toString())
            digit == '1' -> commit(engine().punctuation(','))
            else -> take(engine().inputDigit(digit))
        }
    }

    fun punctuation(ascii: Char, pair: Boolean = true) {
        if (languages.direct) {
            commit(ascii.toString())
            return
        }
        if (!editor.connected) return
        smartPunctuation.disarm()
        val composing = engine().composing()
        val prefix = composer.drain()
        val text = engine().punctuation(ascii)
        val closing = if (pair) engine().closingPair(ascii) else ""
        if (closing.isNotEmpty()) {
            editor.commit(prefix + text + closing)
            editor.moveLeft()
        } else {
            editor.commit(prefix + text)
            val cursor = editor.cursor()
            smartPunctuation.onPunctuation(ascii, text, editor.textBefore(), cursor)
        }
        if (composing) host.refresh()
    }

    fun literal(text: String) {
        if (joinsComposition(text) && !languages.direct && engine().composing()) {
            val result = engine().inputLetter(text.single())
            if (result.accepted) return take(result)
        }
        commit(text)
    }

    private fun joinsComposition(text: String) =
        text == SYLLABLE_BOUNDARY || (text == LONG_VOWEL && languages.mode == MsimeEngine.MODE_JAPANESE)

    fun commit(text: String?) {
        if (text.isNullOrEmpty()) return
        smartPunctuation.disarm()
        val composing = engine().composing()
        val prefix = composer.drain()
        editor.commit(prefix + text)
        if (composing) host.refresh()
    }

    fun paste(text: String) {
        if (text.isEmpty()) return
        smartPunctuation.disarm()
        val composing = engine().composing()
        val prefix = composer.drain()
        editor.paste(prefix, text)
        if (composing) host.refresh()
    }

    fun selectHan(index: Int, last: Boolean) {
        smartPunctuation.disarm()
        commitFromEngine(engine().selectHan(index, last))
        host.refresh()
    }

    fun leaveForLanguageSwitch(fullKeys: Boolean = false) {
        val engine = engine()
        if (!engine.composing()) return
        val letterKeys = fullKeys || settings.keyboardType() == SettingsStore.KEYBOARD_26
        val spelled = when (languages.mode) {
            MsimeEngine.MODE_ENGLISH -> letterKeys

            MsimeEngine.MODE_CHINESE ->
                letterKeys && settings.chineseScheme() != SettingsStore.SCHEME_ZHUYIN && !engine.reading().takenByMode

            else -> false
        }
        if (spelled) editor.commit(engine.commitRaw())
        engine.clear()
    }

    fun select(index: Int) {
        smartPunctuation.disarm()
        recordSelection(index)
        commitFromEngine(engine().select(index))
        host.refresh()
    }

    fun space() {
        if (engine().composing()) {
            if (engine().candidates().isNotEmpty()) recordSelection(0)
            commitFromEngine(engine().space())
            host.refresh()
            return
        }
        val rewrite = smartPunctuation.takeRewrite(editor.textBefore())
        if (rewrite != null) {
            editor.deleteBefore()
            editor.commit("$rewrite ")
            return
        }
        commit(if (languages.direct) " " else engine().space())
    }

    fun swipeSpace(right: Boolean) {
        when {
            engine().composing() -> host.turnCandidatePage(right)
            right -> editor.moveRight()
            else -> editor.moveLeft()
        }
    }

    fun delete(action: Int) {
        smartPunctuation.disarm()
        if (!engine().composing()) {
            editor.deleteBefore()
            return
        }
        if (action == KeyboardLayouts.ACTION_SWIPE_LEFT) engine().clear() else engine().backspace()
        if (!engine().composing()) editor.discardComposing()
        host.refresh()
    }

    fun enter() {
        smartPunctuation.disarm()
        if (engine().composing()) {
            if (spellingZhuyin()) return commitConversion()
            val confirmsOnly = languages.mode == MsimeEngine.MODE_JAPANESE || engine().activeMode() != null
            commitFromEngine(engine().enter())
            host.refresh()
            if (confirmsOnly) return
        }
        editor.enter()
    }

    private fun spellingZhuyin() = !languages.direct &&
        languages.mode == MsimeEngine.MODE_CHINESE &&
        settings.keyboardType() == SettingsStore.KEYBOARD_26 &&
        settings.chineseScheme() == SettingsStore.SCHEME_ZHUYIN

    private fun commitConversion() {
        val text = engine().commitRaw()
        if (text.isEmpty()) editor.discardComposing() else editor.commit(text)
        host.refresh()
    }

    private fun take(result: MsimeEngine.KeyResult) {
        commitFromEngine(result.commit)
        host.refresh()
    }

    private fun commitFromEngine(text: String) {
        if (text.isNotEmpty()) editor.commit(text)
    }

    private fun recordSelection(index: Int) {
        if (languages.mode == MsimeEngine.MODE_CHINESE) records.selected(index)
    }
}

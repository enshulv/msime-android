/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.core.MsimeEngine
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.settings.SettingsStore

class InputController(
    private val engine: () -> MsimeEngine,
    private val editor: EditorGateway,
    private val languages: LanguageState,
    private val privacy: PrivacyGate,
    private val settings: SettingsStore,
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
        { engine().space() },
        { engine().commitRaw() }
    )

    fun disarm() = smartPunctuation.disarm()

    fun selectionChanged(start: Int, end: Int) = smartPunctuation.onSelectionChanged(start, end)

    fun toggleShift() {
        shiftOnce = !shiftOnce
        host.showShift(shiftOnce)
    }

    fun letter(letter: Char) {
        if (!privacy.sensitive) settings.recordKey()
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
            take(engine().inputLetter(typed))
        }
    }

    fun zhuyin(code: Char) = take(engine().inputLetter(code))

    fun digit(digit: Char, action: Int) {
        val swipedUp = action == KeyboardLayouts.ACTION_SWIPE_UP
        when {
            digit == '0' -> if (swipedUp) commit("0") else space()
            swipedUp -> commit(digit.toString())
            digit == '1' -> commit(engine().punctuation(','))
            else -> take(engine().inputDigit(digit))
        }
    }

    fun punctuation(ascii: Char) {
        if (languages.direct) {
            commit(ascii.toString())
            return
        }
        if (!editor.connected) return
        smartPunctuation.disarm()
        val prefix = composer.drain()
        val text = engine().punctuation(ascii)
        val closing = engine().closingPair(ascii)
        if (closing.isNotEmpty()) {
            editor.commit(prefix + text + closing)
            editor.moveLeft()
        } else {
            editor.commit(prefix + text)
            val cursor = editor.cursor()
            smartPunctuation.onPunctuation(ascii, text, editor.textBefore(), cursor)
        }
        afterDrain(prefix)
    }

    fun commit(text: String?) {
        if (text.isNullOrEmpty()) return
        smartPunctuation.disarm()
        val prefix = composer.drain()
        editor.commit(prefix + text)
        afterDrain(prefix)
        record(text)
    }

    fun leaveForLanguageSwitch() {
        val engine = engine()
        if (!engine.composing()) return
        val letterKeys = settings.keyboardType() == SettingsStore.KEYBOARD_26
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
        commitFromEngine(engine().select(index))
        host.refresh()
    }

    fun space() {
        if (engine().composing()) {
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
        host.refresh()
    }

    fun enter() {
        smartPunctuation.disarm()
        if (engine().composing()) {
            val text = engine().space()
            if (text.isNotEmpty()) editor.commit(text)
            host.refresh()
        }
        editor.enter()
    }

    private fun take(result: MsimeEngine.KeyResult) {
        commitFromEngine(result.commit)
        host.refresh()
    }

    private fun commitFromEngine(text: String) {
        if (text.isNotEmpty() && editor.commit(text)) record(text)
    }

    private fun afterDrain(prefix: String) {
        if (prefix.isEmpty()) return
        record(prefix)
        host.refresh()
    }

    private fun record(text: String) {
        if (!privacy.sensitive) settings.recordCommittedText(text)
    }
}

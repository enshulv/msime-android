/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.KeyEvent
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.JapaneseForm
import app.msime.android.engine.ZhuyinKeyKind
import app.msime.android.engine.ZhuyinOutcome
import app.msime.android.engine.activeMode
import app.msime.android.engine.commitJapanese
import app.msime.android.engine.deleteForward
import app.msime.android.engine.enter
import app.msime.android.engine.finishComposition
import app.msime.android.engine.moveCaret
import app.msime.android.engine.zhuyinActive
import app.msime.android.engine.zhuyinKey
import app.msime.android.keyboard.CandidatePages

interface HardwareHost {
    val ready: Boolean
    val direct: Boolean
    val mode: Int
    val scheme: Int
    val panelOpen: Boolean
    val app: String?
    val pageSize: Int
    val page: Int
    val listOpen: Boolean
        get() = false
    val numeric: Boolean
        get() = false
    val fullWidth: Boolean
        get() = false

    val split: CandidatePages?
        get() = null

    fun commit(text: String)
    fun commitPair(opening: String, closing: String)
    fun refresh()
    fun keyed()
    fun chose(index: Int)
    fun discardComposition()
    fun show(highlight: Int)
    fun closePanel()
    fun switchToEnglish()
    fun toggle(shortcut: Shortcut): Boolean
    fun punctuationLocked()
}

class EngineHardwareTarget(private val engine: MsimeEngine, private val host: HardwareHost) : HardwareTarget {
    private val composer =
        Composer(engine::composing, engine::preedit, engine::finishComposition, engine::commitRaw, engine::zhuyinActive)

    override fun screen(): HardwareScreen {
        val composing = host.ready && engine.composing()
        return HardwareScreen(
            ready = host.ready,
            direct = host.direct,
            mode = host.mode,
            scheme = host.scheme,
            composing = composing,
            raw = if (composing) engine.raw() else "",
            candidates = if (composing) engine.candidates().map { it.text } else emptyList(),
            pageSize = host.pageSize,
            page = host.page,
            split = host.split,
            panelOpen = host.panelOpen,
            app = host.app,
            listOpen = host.listOpen,
            numeric = host.numeric,
            fullWidth = host.fullWidth,
            inQuickMode = composing && engine.activeMode() != null
        )
    }

    override fun feed(char: Char): Boolean {
        val result = engine.inputLetterAsTyped(char)
        if (result.accepted && char.isLetter()) host.keyed()
        if (result.accepted) deliver(result.commit)
        return result.accepted
    }

    override fun keyedLiteral(char: Char) = deliver(widened(char).toString())

    override fun finish(highlight: Int) {
        if (!engine.composing()) return
        settle(finished(highlight))
    }

    private fun finished(highlight: Int): String {
        if (!engine.composing()) return ""
        if (engine.candidates().isNotEmpty()) host.chose(highlight)
        return engine.finishComposition(highlight)
    }

    private fun widened(char: Char): Char = if (char == ' ') IDEOGRAPHIC_SPACE else char + ASCII_TO_FULL_WIDTH

    override fun schemeKey(stroke: Stroke, highlight: Int, listOpen: Boolean): HardwareAction {
        val composing = engine.composing()
        val key = engine.zhuyinKey(kindOf(stroke), stroke.char ?: NO_CHAR, modifiersOf(stroke), listOpen)
        if (key.commit.isNotEmpty()) {
            deliver(key.commit)
        } else {
            if (composing && !engine.composing()) host.discardComposition()
            host.refresh()
        }
        return when (key.outcome) {
            ZhuyinOutcome.PASS -> HardwareAction.PassThrough
            ZhuyinOutcome.HANDLED -> HardwareAction.Consume
            ZhuyinOutcome.OPEN_LIST -> HardwareAction.OpenList
            ZhuyinOutcome.CLOSE_LIST -> HardwareAction.CloseList
            ZhuyinOutcome.SELECT_HIGHLIGHTED -> HardwareAction.SelectListed(highlight)
            ZhuyinOutcome.SELECT_ON_PAGE -> HardwareAction.SelectNumbered(key.ordinal)
            ZhuyinOutcome.HIGHLIGHT_PREVIOUS -> HardwareAction.MoveHighlight(-1)
            ZhuyinOutcome.HIGHLIGHT_NEXT -> HardwareAction.MoveHighlight(1)
            ZhuyinOutcome.PREVIOUS_PAGE -> HardwareAction.Page(-1, PagingGroup.PAGE)
            ZhuyinOutcome.NEXT_PAGE -> HardwareAction.Page(1, PagingGroup.PAGE)
        }
    }

    override fun punctuate(char: Char, literal: Boolean, highlight: Int) {
        if (highlight > 0) finish(highlight)
        val prefix = composer.drain()
        val mark = if (literal) char.toString() else engine.punctuation(char)
        val closing = if (literal) "" else engine.closingPair(char)
        if (closing.isEmpty()) {
            deliver(prefix + mark)
        } else {
            host.commitPair(prefix + mark, closing)
            host.refresh()
        }
    }

    override fun space() {
        val offered = engine.candidates().isNotEmpty()
        val text = engine.space()
        if (offered && text.isNotEmpty()) host.chose(0)
        deliver(text)
    }

    override fun select(index: Int) {
        host.chose(index)
        deliver(engine.select(index))
    }

    override fun selectEdge(index: Int, last: Boolean) {
        host.chose(index)
        deliver(engine.selectHan(index, last))
    }

    override fun commitRaw() {
        val composing = engine.composing()
        val text = if (engine.activeMode() != null) engine.enter() else engine.commitRaw()
        if (composing) settle(text) else deliver(text)
    }

    override fun commitQuanpin() {
        val pinyin = engine.reading().syllables.joinToString("") { it.text }
        if (pinyin.isEmpty()) {
            commitRaw()
            return
        }
        engine.clear()
        deliver(pinyin)
    }

    override fun backspace() {
        engine.backspace()
        if (!engine.composing()) host.discardComposition()
        host.refresh()
    }

    override fun cancel() {
        engine.clear()
        host.discardComposition()
        host.refresh()
    }

    override fun commitJapanese(form: JapaneseForm) = deliver(engine.commitJapanese(form))

    override fun deleteForward() {
        val chosen = engine.deleteForward().orEmpty()
        if (chosen.isEmpty() && !engine.composing()) host.discardComposition()
        deliver(chosen)
    }

    override fun moveCaret(delta: Int) {
        engine.moveCaret(delta)
        host.refresh()
    }

    override fun closePanel() = host.closePanel()

    override fun switchToEnglish() = host.switchToEnglish()

    override fun toggle(shortcut: Shortcut) = host.toggle(shortcut)

    override fun punctuationLocked() = host.punctuationLocked()

    override fun show(highlight: Int) = host.show(highlight)

    private fun settle(text: String) {
        if (text.isEmpty() && !engine.composing()) host.discardComposition()
        deliver(text)
    }

    private fun deliver(text: String) {
        if (text.isNotEmpty()) host.commit(text)
        host.refresh()
    }

    private fun kindOf(stroke: Stroke): ZhuyinKeyKind = when (stroke.keyCode) {
        KeyEvent.KEYCODE_SPACE -> ZhuyinKeyKind.SPACE
        KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> ZhuyinKeyKind.ENTER
        KeyEvent.KEYCODE_DEL -> ZhuyinKeyKind.BACKSPACE
        KeyEvent.KEYCODE_ESCAPE -> ZhuyinKeyKind.ESCAPE
        KeyEvent.KEYCODE_TAB -> ZhuyinKeyKind.TAB
        KeyEvent.KEYCODE_DPAD_UP -> ZhuyinKeyKind.UP
        KeyEvent.KEYCODE_DPAD_DOWN -> ZhuyinKeyKind.DOWN
        KeyEvent.KEYCODE_DPAD_LEFT -> ZhuyinKeyKind.LEFT
        KeyEvent.KEYCODE_DPAD_RIGHT -> ZhuyinKeyKind.RIGHT
        KeyEvent.KEYCODE_MOVE_HOME -> ZhuyinKeyKind.HOME
        KeyEvent.KEYCODE_MOVE_END -> ZhuyinKeyKind.END
        KeyEvent.KEYCODE_FORWARD_DEL -> ZhuyinKeyKind.DELETE
        KeyEvent.KEYCODE_INSERT -> ZhuyinKeyKind.INSERT
        KeyEvent.KEYCODE_PAGE_UP -> ZhuyinKeyKind.PAGE_UP
        KeyEvent.KEYCODE_PAGE_DOWN -> ZhuyinKeyKind.PAGE_DOWN
        in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_RIGHT_PAREN -> ZhuyinKeyKind.NUMPAD
        else -> if (stroke.char != null) ZhuyinKeyKind.CHAR else ZhuyinKeyKind.OTHER
    }

    private fun modifiersOf(stroke: Stroke): Int {
        var modifiers = 0
        if (stroke.shift) modifiers = modifiers or SHIFT
        if (stroke.capsLock) modifiers = modifiers or CAPS_LOCK
        return modifiers
    }

    private companion object {
        const val IDEOGRAPHIC_SPACE = '\u3000'
        const val ASCII_TO_FULL_WIDTH = 0xFEE0
        const val NO_CHAR = '\u0000'
        const val SHIFT = 1
        const val CAPS_LOCK = 8
    }
}

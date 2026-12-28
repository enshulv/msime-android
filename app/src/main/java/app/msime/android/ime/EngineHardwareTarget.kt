/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.KeyEvent
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.Departure
import app.msime.android.engine.EngineScheme
import app.msime.android.engine.JapaneseForm
import app.msime.android.engine.PagingGroup
import app.msime.android.engine.ZhuyinKeyKind
import app.msime.android.engine.ZhuyinOutcome
import app.msime.android.engine.activeMode
import app.msime.android.engine.commitJapanese
import app.msime.android.engine.deleteForward
import app.msime.android.engine.fullPinyin
import app.msime.android.engine.inputKana
import app.msime.android.engine.inputPagedHelpcode
import app.msime.android.engine.leave
import app.msime.android.engine.moveCaret
import app.msime.android.engine.pickedText
import app.msime.android.engine.shuangpinCodes
import app.msime.android.engine.zhuyinActive
import app.msime.android.engine.zhuyinKey
import app.msime.android.keyboard.CandidatePages

interface HardwareHost {
    val ready: Boolean
    val direct: Boolean
    val mode: Int
    val scheme: EngineScheme
    val panelOpen: Boolean
    val app: String?
    val pageSize: Int
    val page: Int
    val listOpen: Boolean
        get() = false
    val jis: Boolean
        get() = false
    val numeric: Boolean
        get() = false
    val addressBreaks: String
        get() = ""
    val fullWidth: Boolean
        get() = false

    val split: CandidatePages?
        get() = null

    fun commit(text: String)
    fun punctuate(char: Char, literal: Boolean, highlight: Int)
    fun refresh()
    fun show(highlight: Int)
    fun closePanel()
    fun switchToEnglish()
    fun toggle(shortcut: Shortcut): Boolean
    fun punctuationLocked()
    fun literal(text: String)
    fun finish(highlight: Int)
    fun keyed()
    fun chose(index: Int)
}

class EngineHardwareTarget(private val engine: MsimeEngine, private val host: HardwareHost) : HardwareTarget {
    override fun screen(): HardwareScreen {
        val composing = host.ready && engine.composing()
        return HardwareScreen(
            ready = host.ready,
            direct = host.direct,
            mode = host.mode,
            shuangpinCodes = host.scheme.shuangpinCodes,
            fullPinyin = host.scheme.fullPinyin,
            composing = composing,
            raw = if (composing) engine.raw() else "",
            candidates = if (composing) engine.candidates().map { it.text } else emptyList(),
            pageSize = host.pageSize,
            page = host.page,
            split = host.split,
            panelOpen = host.panelOpen,
            app = host.app,
            zhuyin = host.ready && engine.zhuyinActive(),
            listOpen = host.listOpen,
            jis = host.jis,
            numeric = host.numeric,
            fullWidth = host.fullWidth,
            inQuickMode = composing && engine.activeMode() != null,
            addressBreaks = host.addressBreaks
        )
    }

    override fun feed(char: Char): Boolean {
        val result = engine.inputLetterAsTyped(char)
        if (result.accepted && char.isLetter()) host.keyed()
        if (result.accepted) deliver(result.commit)
        return result.accepted
    }

    override fun kana(char: Char) = deliver(engine.inputKana(char).commit)

    override fun feedPaged(char: Char, group: PagingGroup): Boolean {
        val narrowed = engine.inputPagedHelpcode(char, group)
        if (narrowed) host.refresh()
        return narrowed
    }

    override fun keyedLiteral(char: Char) {
        host.literal(char.toString())
        host.refresh()
    }

    override fun finish(highlight: Int) {
        host.finish(highlight)
        host.refresh()
    }

    override fun schemeKey(stroke: Stroke, highlight: Int, listOpen: Boolean): HardwareAction {
        val kind = kindOf(stroke)
        val key = engine.zhuyinKey(kind, stroke.char ?: NO_CHAR, modifiersOf(stroke), listOpen)
        if (kind == ZhuyinKeyKind.CHAR && key.outcome == ZhuyinOutcome.HANDLED) host.keyed()
        deliver(key.commit)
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
        if (highlight > 0) host.chose(highlight)
        host.punctuate(char, literal, highlight)
        host.refresh()
    }

    override fun space() = deliver(engine.spaceChoosing { host.chose(0) })

    override fun select(index: Int) {
        deliver(engine.select(index))
        chosen(index)
    }

    override fun selectEdge(index: Int, last: Boolean) {
        deliver(engine.selectHan(index, last))
        chosen(index)
    }

    private fun chosen(index: Int) {
        if (engine.pickedText().isEmpty()) host.chose(index)
    }

    override fun enter() = confirm(Departure.HARDWARE_CONFIRMED)

    override fun commitQuanpin() = confirm(Departure.FULL_PINYIN_REQUESTED)

    private fun confirm(departure: Departure): Boolean {
        val left = engine.leave(departure)
        deliver(left.text)
        return left.passesKey
    }

    override fun backspace() {
        engine.backspace()
        host.refresh()
    }

    override fun cancel() = deliver(engine.leave(Departure.CANCELLED).text)

    override fun commitJapanese(form: JapaneseForm) = deliver(engine.commitJapanese(form))

    override fun deleteForward() = deliver(engine.deleteForward().orEmpty())

    override fun moveCaret(delta: Int) {
        engine.moveCaret(delta)
        host.refresh()
    }

    override fun closePanel() = host.closePanel()

    override fun switchToEnglish() = host.switchToEnglish()

    override fun toggle(shortcut: Shortcut) = host.toggle(shortcut)

    override fun punctuationLocked() = host.punctuationLocked()

    override fun show(highlight: Int) = host.show(highlight)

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
        const val NO_CHAR = '\u0000'
        const val SHIFT = 1
        const val CAPS_LOCK = 8
    }
}

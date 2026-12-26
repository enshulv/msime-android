/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.KeyEvent
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.JapaneseForm

interface HardwareTarget {
    fun screen(): HardwareScreen
    fun feed(char: Char): Boolean
    fun schemeKey(stroke: Stroke, highlight: Int, listOpen: Boolean): HardwareAction
    fun keyedLiteral(char: Char)
    fun finish(highlight: Int)
    fun punctuate(char: Char, literal: Boolean, highlight: Int)
    fun space()
    fun select(index: Int)
    fun selectEdge(index: Int, last: Boolean)
    fun commitRaw()
    fun commitQuanpin()
    fun commitJapanese(form: JapaneseForm)
    fun backspace()
    fun deleteForward()
    fun moveCaret(delta: Int)
    fun cancel()
    fun closePanel()
    fun switchToEnglish()
    fun toggle(shortcut: Shortcut): Boolean
    fun punctuationLocked()
    fun show(highlight: Int)
}

class HardwareController(private val target: HardwareTarget, private val bindings: () -> HardwareBindings) {
    private val consumed = mutableSetOf<Int>()
    private var lone: LonePress? = null
    private var highlight = 0
    private var composition: Composition = Composition("", emptyList())
    private var minusHeld = false
    private var listing = false

    fun reset() {
        lone = null
        highlight = 0
        composition = Composition("", emptyList())
        minusHeld = false
        listing = false
    }

    fun interrupt() {
        lone = null
    }

    fun onKeyDown(stroke: Stroke, time: Long): Boolean {
        if (stroke.keyCode in MODIFIERS) {
            lone = if (stroke.repeat == 0 && isAlone(stroke)) LonePress(stroke.keyCode, time) else null
            return false
        }
        lone = null
        if (stroke.repeat > 0 && stroke.keyCode in ONCE_PER_PRESS && stroke.keyCode in consumed) return true
        val screen = observe()
        val context = HardwareContext(screen, highlight, minusHeld)
        minusHeld = false
        val handled = perform(HardwareDecision.press(stroke, context, bindings()), screen)
        settle()
        if (handled) consumed.add(stroke.keyCode) else consumed.remove(stroke.keyCode)
        return handled
    }

    fun onKeyUp(keyCode: Int, time: Long): Boolean {
        val press = lone?.takeIf { it.keyCode == keyCode }
        if (press != null) {
            lone = null
            val screen = observe()
            val context = HardwareContext(screen, highlight, minusHeld)
            perform(HardwareDecision.release(keyCode, time - press.time, context, bindings()), screen)
            settle()
        }
        return consumed.remove(keyCode)
    }

    private fun isAlone(stroke: Stroke): Boolean {
        if (stroke.alt || stroke.meta) return false
        val shift = stroke.keyCode == KeyEvent.KEYCODE_SHIFT_LEFT || stroke.keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT
        return if (shift) !stroke.ctrl else !stroke.shift
    }

    private fun observe(): HardwareScreen {
        val screen = target.screen()
        if (Composition(screen.raw, screen.candidates) != composition) {
            restart(screen)
        } else if (screen.page != screen.pages.pageOf(highlight)) {
            highlight = maxOf(screen.pages.startOf(screen.page), firstListed(screen))
            minusHeld = false
            target.show(highlight)
        } else if (highlight > 0) {
            target.show(highlight)
        }
        return screen
    }

    private fun settle() {
        val screen = target.screen()
        if (Composition(screen.raw, screen.candidates) == composition) return
        restart(screen)
    }

    private fun restart(screen: HardwareScreen) {
        composition = Composition(screen.raw, screen.candidates)
        minusHeld = false
        listing = false
        val start = screen.pages.startOf(screen.page)
        val moved = highlight != start
        highlight = start
        if (moved) target.show(start)
    }

    private fun moveTo(index: Int) {
        highlight = index
        target.show(index)
    }

    private fun perform(action: HardwareAction, screen: HardwareScreen): Boolean {
        val count = screen.candidates.size
        when (action) {
            HardwareAction.PassThrough -> return false

            HardwareAction.EscapeToEnglish -> {
                target.switchToEnglish()
                return false
            }

            HardwareAction.Consume -> Unit

            is HardwareAction.Feed -> return target.feed(action.char) || perform(action.otherwise, screen)

            is HardwareAction.Keyed -> target.keyedLiteral(action.char)

            HardwareAction.CommitThenPass -> {
                target.finish(highlight)
                return false
            }

            is HardwareAction.Punctuate -> {
                target.punctuate(action.char, action.literal, highlight)
            }

            is HardwareAction.SelectOnPage -> screen.pages.indexOnPage(
                screen.page,
                action.index + 1
            )?.let(target::select)

            is HardwareAction.SelectAt -> select(action.index, count)

            is HardwareAction.SelectEdge -> target.selectEdge(highlight, action.last)

            is HardwareAction.SchemeKey -> return schemeKey(action, screen)

            HardwareAction.OpenList -> openList()

            HardwareAction.CloseList -> closeList(screen)

            is HardwareAction.SelectListed -> selectListed(action.index, screen)

            is HardwareAction.SelectNumbered -> {
                screen.pages.indexOnPage(screen.page, action.ordinal)?.let { selectListed(it, screen) }
            }

            HardwareAction.CommitHighlighted -> if (highlight == 0) target.space() else target.select(highlight)

            HardwareAction.CommitRaw -> target.commitRaw()

            HardwareAction.CommitQuanpin -> target.commitQuanpin()

            is HardwareAction.CommitJapanese -> target.commitJapanese(action.form)

            HardwareAction.Backspace -> target.backspace()

            HardwareAction.DeleteForward -> target.deleteForward()

            HardwareAction.Cancel -> target.cancel()

            HardwareAction.ClosePanel -> target.closePanel()

            is HardwareAction.Page -> page(action, screen)

            is HardwareAction.MoveHighlight -> {
                val first = firstListed(screen)
                val next = (highlight + action.delta).coerceIn(first, maxOf(first, count - 1))
                if (next != highlight) moveTo(next)
            }

            is HardwareAction.MoveCaret -> target.moveCaret(action.delta)

            is HardwareAction.Toggle -> return target.toggle(action.shortcut)

            HardwareAction.PunctuationLocked -> target.punctuationLocked()
        }
        return true
    }

    private fun schemeKey(action: HardwareAction.SchemeKey, screen: HardwareScreen): Boolean {
        val asked = target.schemeKey(action.stroke, highlight, listing || screen.listOpen)
        return perform(if (asked == HardwareAction.PassThrough) action.otherwise else asked, screen)
    }

    private fun openList() {
        listing = true
        moveTo(FIRST_REVISION)
    }

    private fun closeList(screen: HardwareScreen) {
        listing = false
        if (screen.listOpen) target.closePanel()
        moveTo(0)
    }

    private fun selectListed(index: Int, screen: HardwareScreen) {
        if (index >= screen.candidates.size) return
        closeList(screen)
        target.select(index)
    }

    private fun firstListed(screen: HardwareScreen): Int =
        if (listing || (screen.listOpen && screen.spellsZhuyin)) FIRST_REVISION else 0

    private fun select(index: Int, count: Int) {
        if (index < count) target.select(index)
    }

    private fun page(action: HardwareAction.Page, screen: HardwareScreen) {
        val pages = screen.pages
        val current = pages.pageOf(highlight)
        var next = (current + action.delta).coerceAtLeast(0)
        while (next > 0 && pages.start(next) == null) next--
        if (next == current) return
        moveTo(maxOf(pages.startOf(next), firstListed(screen)))
        minusHeld = screen.mode == MsimeEngine.MODE_JAPANESE &&
            action.group == PagingGroup.MINUS_EQUAL &&
            next == 0
    }

    private data class Composition(val raw: String, val candidates: List<String>)

    private data class LonePress(val keyCode: Int, val time: Long)

    private companion object {
        const val FIRST_REVISION = 1
        val ONCE_PER_PRESS =
            setOf(KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)
        val MODIFIERS = setOf(
            KeyEvent.KEYCODE_SHIFT_LEFT,
            KeyEvent.KEYCODE_SHIFT_RIGHT,
            KeyEvent.KEYCODE_CTRL_LEFT,
            KeyEvent.KEYCODE_CTRL_RIGHT
        )
    }
}

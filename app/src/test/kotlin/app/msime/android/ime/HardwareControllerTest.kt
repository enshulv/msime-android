/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.KeyEvent
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.JapaneseForm
import app.msime.android.engine.PagingGroup
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HardwareControllerTest {
    private class Editor : HardwareTarget {
        var screen = HardwareScreen(shuangpinCodes = false, fullPinyin = true, pageSize = 5)
        var scheme: HardwareAction = HardwareAction.PassThrough
        var accepts: (Char) -> Boolean = { it.isLetter() }
        var acceptsPaged = false
        val calls = mutableListOf<String>()
        var shown = 0

        fun compose(raw: String, count: Int = 12) {
            screen = screen.copy(composing = raw.isNotEmpty(), raw = raw, candidates = List(count) { "词$it" }, page = 0)
        }

        override fun screen() = screen

        override fun feed(char: Char): Boolean {
            if (!accepts(char)) return false
            calls.add("feed $char")
            compose(screen.raw + char)
            return true
        }

        override fun feedPaged(char: Char, group: PagingGroup): Boolean {
            if (!acceptsPaged) return false
            calls.add("paged $char $group")
            compose(screen.raw + char)
            return true
        }

        override fun keyedLiteral(char: Char) {
            calls.add("keyed $char")
        }

        override fun finish(highlight: Int) {
            calls.add("finish $highlight")
        }

        override fun backspace() {
            calls.add("backspace")
            compose(screen.raw.dropLast(1))
        }

        override fun show(highlight: Int) {
            shown = highlight
            screen = screen.copy(page = highlight / screen.pageSize)
        }

        private fun record(call: String) {
            calls.add(call)
        }

        override fun punctuate(char: Char, literal: Boolean, highlight: Int) =
            record("punctuate $char $literal $highlight")
        override fun space() = record("space")
        override fun kana(char: Char) = record("kana $char")
        override fun select(index: Int) = record("select $index")
        override fun selectEdge(index: Int, last: Boolean) = record("edge $index $last")
        override fun enter(): Boolean {
            record("enter")
            return false
        }

        override fun commitQuanpin(): Boolean {
            record("quanpin")
            return false
        }
        override fun commitJapanese(form: JapaneseForm) = record("japanese $form")
        override fun deleteForward() = record("deleteForward")
        override fun moveCaret(delta: Int) = record("caret $delta")
        override fun cancel() = record("cancel")
        override fun closePanel() = record("closePanel")
        override fun switchToEnglish() = record("english")
        var toggles = true
        override fun toggle(shortcut: Shortcut) = toggles.also { if (it) record("toggle $shortcut") }
        override fun punctuationLocked() = record("locked")
        override fun schemeKey(stroke: Stroke, highlight: Int, listOpen: Boolean): HardwareAction = scheme
    }

    private val settings = SettingsStore(FakeContext())
    private val editor = Editor()
    private val controller = HardwareController(editor) { HardwareBindings.read(settings) }
    private var time = 0L

    private fun down(stroke: Stroke) = controller.onKeyDown(stroke, time)

    private fun up(keyCode: Int) = controller.onKeyUp(keyCode, time)

    private fun press(keyCode: Int) = down(Stroke(keyCode)).also { up(keyCode) }

    private fun type(char: Char, keyCode: Int = KeyEvent.KEYCODE_UNKNOWN) =
        down(Stroke(keyCode, char)).also { up(keyCode) }

    private fun called(): List<String> = editor.calls.toList().also { editor.calls.clear() }

    @Test
    fun lettersReachTheEngineAndRejectedOnesTheApplication() {
        assertTrue(type('n'))
        assertEquals(listOf("feed n"), called())
        editor.compose("")
        editor.accepts = { false }
        assertFalse(type('n'))
        assertEquals(emptyList<String>(), called())
    }

    @Test
    fun aRejectedPunctuationMarkIsCommittedThroughThePunctuationTable() {
        assertTrue(type(','))
        assertEquals(listOf("punctuate , false 0"), called())
    }

    @Test
    fun movingTheHighlightIsReportedAsBrowsingUntilTheListIsReplaced() {
        editor.compose("ni")
        assertFalse(controller.browsing)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue(controller.browsing)
        type('h')
        assertFalse(controller.browsing)
    }

    @Test
    fun punctuationCommitsTheHighlightedCandidateFirst() {
        editor.compose("ni")
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        type(';')
        assertEquals(listOf("punctuate ; false 1"), called())
    }

    @Test
    fun aShortcutThatCannotActIsLeftToTheApplication() {
        val stroke = Stroke(KeyEvent.KEYCODE_E, ctrl = true, shift = true)
        assertTrue(down(stroke))
        assertTrue(up(KeyEvent.KEYCODE_E))
        editor.toggles = false
        assertFalse(down(stroke))
        assertFalse(up(KeyEvent.KEYCODE_E))
        assertEquals(listOf("toggle ENGLISH_CANDIDATES"), called())
    }

    @Test
    fun aModifierUsedByAnotherShortcutDoesNotSwitchLanguageOnRelease() {
        down(Stroke(KeyEvent.KEYCODE_CTRL_LEFT, ctrl = true))
        controller.interrupt()
        up(KeyEvent.KEYCODE_CTRL_LEFT)
        assertEquals(emptyList<String>(), called())
    }

    @Test
    fun theReleaseOfAConsumedKeyIsConsumedToo() {
        assertTrue(down(Stroke(KeyEvent.KEYCODE_N, 'n')))
        assertTrue(up(KeyEvent.KEYCODE_N))
        assertFalse(up(KeyEvent.KEYCODE_N))
        editor.compose("")
        assertFalse(down(Stroke(KeyEvent.KEYCODE_ENTER)))
        assertFalse(up(KeyEvent.KEYCODE_ENTER))
    }

    @Test
    fun aHeldBackspaceHandsOverToTheApplicationOnceTheCompositionIsGone() {
        editor.compose("n")
        assertTrue(down(Stroke(KeyEvent.KEYCODE_DEL)))
        assertFalse(down(Stroke(KeyEvent.KEYCODE_DEL, repeat = 1)))
        assertFalse(up(KeyEvent.KEYCODE_DEL))
    }

    @Test
    fun aHeldEscapeThatCancelledTheCompositionNeverReachesTheApplication() {
        settings.setString("input.vim_mode_apps", "vim")
        editor.screen = editor.screen.copy(app = "vim")
        editor.compose("ni")
        assertTrue(down(Stroke(KeyEvent.KEYCODE_ESCAPE)))
        editor.compose("")
        assertTrue(down(Stroke(KeyEvent.KEYCODE_ESCAPE, repeat = 1)))
        assertTrue(up(KeyEvent.KEYCODE_ESCAPE))
        assertEquals(listOf("cancel"), called())
        assertFalse(down(Stroke(KeyEvent.KEYCODE_ESCAPE)))
        assertEquals(listOf("english"), called())
        assertFalse(up(KeyEvent.KEYCODE_ESCAPE))
    }

    @Test
    fun arrowsMoveTheHighlightAcrossPagesAndSpaceCommitsIt() {
        editor.compose("ni")
        press(KeyEvent.KEYCODE_SPACE)
        assertEquals(listOf("space"), called())
        repeat(6) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        assertEquals(6, editor.shown)
        assertEquals(1, editor.screen.page)
        press(KeyEvent.KEYCODE_SPACE)
        assertEquals(listOf("select 6"), called())
        repeat(20) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        assertEquals(11, editor.shown)
        repeat(20) { press(KeyEvent.KEYCODE_DPAD_LEFT) }
        assertEquals(0, editor.shown)
    }

    @Test
    fun pagingKeysStopAtBothEndsAndStayInTheInputMethod() {
        editor.compose("ni")
        assertTrue(press(KeyEvent.KEYCODE_PAGE_UP))
        assertEquals(0, editor.shown)
        repeat(5) { assertTrue(press(KeyEvent.KEYCODE_PAGE_DOWN)) }
        assertEquals(10, editor.shown)
        assertEquals(2, editor.screen.page)
        assertEquals(emptyList<String>(), called())
    }

    @Test
    fun digitsSelectOnTheCurrentPage() {
        editor.compose("ni")
        press(KeyEvent.KEYCODE_PAGE_DOWN)
        assertTrue(type('2'))
        assertEquals(listOf("select 6"), called())
        press(KeyEvent.KEYCODE_PAGE_DOWN)
        assertTrue(type('3'))
        assertEquals(emptyList<String>(), called())
    }

    @Test
    fun aPageTurnedByTouchMovesTheHighlightToThatPage() {
        editor.compose("ni")
        press(KeyEvent.KEYCODE_SPACE)
        editor.screen = editor.screen.copy(page = 2)
        called()
        press(KeyEvent.KEYCODE_SPACE)
        assertEquals(listOf("select 10"), called())
    }

    @Test
    fun aNewCompositionStartsAtTheFirstCandidate() {
        editor.compose("ni")
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        type('h', KeyEvent.KEYCODE_H)
        called()
        press(KeyEvent.KEYCODE_SPACE)
        assertEquals(listOf("space"), called())
        assertEquals(0, editor.shown)
    }

    @Test
    fun wordToCharacterUsesTheHighlightedCandidate() {
        editor.compose("zhongguo")
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        type('[')
        assertEquals(listOf("edge 1 false"), called())
    }

    @Test
    fun secondAndThirdKeysNeedThatManyCandidates() {
        settings.setBool("input.second_third_semicolon_quote", true)
        editor.compose("ni")
        type(';')
        assertEquals(listOf("select 1"), called())
    }

    @Test
    fun aHelperCodeTypedAfterPagingCanBeTakenBack() {
        editor.compose("aa")
        editor.acceptsPaged = true
        press(KeyEvent.KEYCODE_TAB)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_TAB)
        called()
        type('e', KeyEvent.KEYCODE_E)
        assertEquals(listOf("paged e TAB"), called())
        press(KeyEvent.KEYCODE_DEL)
        assertEquals(listOf("backspace"), called())
        assertEquals("aa", editor.screen.raw)
        assertEquals(10, editor.shown)
        type('e', KeyEvent.KEYCODE_E)
        assertEquals(listOf("paged e TAB"), called())
    }

    @Test
    fun aRefusedHelperCodeIsAnOrdinaryLetter() {
        editor.compose("aa")
        press(KeyEvent.KEYCODE_TAB)
        type('e', KeyEvent.KEYCODE_E)
        assertEquals(listOf("feed e"), called())
    }

    @Test
    fun theFirstLongVowelAfterPagingBackToTheFirstPageIsIgnored() {
        editor.screen = editor.screen.copy(mode = MsimeEngine.MODE_JAPANESE)
        editor.accepts = { it.isLetter() || it == '-' }
        editor.compose("ka")
        type('=')
        type('-')
        assertEquals(0, editor.screen.page)
        assertTrue(type('-'))
        assertEquals(emptyList<String>(), called())
        type('-')
        assertEquals(listOf("feed -"), called())
    }

    @Test
    fun aLoneModifierActsOnReleaseAndStaysVisibleToTheApplication() {
        assertFalse(down(Stroke(KeyEvent.KEYCODE_SHIFT_LEFT, shift = true)))
        assertFalse(up(KeyEvent.KEYCODE_SHIFT_LEFT))
        assertEquals(listOf("toggle LANGUAGE"), called())
    }

    @Test
    fun aModifierUsedWithAnotherKeyIsNotALonePress() {
        down(Stroke(KeyEvent.KEYCODE_SHIFT_LEFT, shift = true))
        type('N', KeyEvent.KEYCODE_N)
        up(KeyEvent.KEYCODE_SHIFT_LEFT)
        assertEquals(listOf("feed N"), called())
        down(Stroke(KeyEvent.KEYCODE_CTRL_LEFT, ctrl = true))
        down(Stroke(KeyEvent.KEYCODE_SHIFT_LEFT, ctrl = true, shift = true))
        up(KeyEvent.KEYCODE_SHIFT_LEFT)
        up(KeyEvent.KEYCODE_CTRL_LEFT)
        assertEquals(emptyList<String>(), called())
    }

    @Test
    fun aQuickShiftSelectsTheSecondCandidateAndASlowOneDoesNothing() {
        settings.setBool("input.second_third_shift", true)
        editor.compose("ni")
        down(Stroke(KeyEvent.KEYCODE_SHIFT_LEFT, shift = true))
        time += 200
        up(KeyEvent.KEYCODE_SHIFT_LEFT)
        assertEquals(listOf("select 1"), called())
        down(Stroke(KeyEvent.KEYCODE_SHIFT_LEFT, shift = true))
        time += 800
        up(KeyEvent.KEYCODE_SHIFT_LEFT)
        assertEquals(emptyList<String>(), called())
    }

    @Test
    fun resettingForgetsPressedKeys() {
        down(Stroke(KeyEvent.KEYCODE_SHIFT_LEFT, shift = true))
        controller.reset()
        up(KeyEvent.KEYCODE_SHIFT_LEFT)
        assertEquals(emptyList<String>(), called())
    }

    @Test
    fun anOpenGridOutsideZhuyinKeepsTheFirstCandidateInReach() {
        editor.compose("shi")
        editor.screen = editor.screen.copy(listOpen = true)
        press(KeyEvent.KEYCODE_PAGE_DOWN)
        press(KeyEvent.KEYCODE_PAGE_UP)
        assertEquals(0, editor.shown)
    }

    @Test
    fun aZhuyinGridOpenedByTouchKeepsTheWholeStringOutOfTheHighlight() {
        editor.screen = editor.screen.copy(zhuyin = true)
        editor.compose("su3")
        editor.screen = editor.screen.copy(listOpen = true)
        editor.scheme = HardwareAction.MoveHighlight(-1)
        press(KeyEvent.KEYCODE_DPAD_UP)
        assertEquals(1, editor.shown)
    }
}

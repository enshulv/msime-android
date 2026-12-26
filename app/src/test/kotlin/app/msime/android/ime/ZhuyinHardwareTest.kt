/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.KeyEvent
import app.msime.android.core.MsimeEngine
import app.msime.android.service.ServiceHarness
import app.msime.android.service.application
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ZhuyinHardwareTest {
    private class Host : HardwareHost {
        override val ready = true
        override val direct = false
        override val mode = MsimeEngine.MODE_CHINESE
        override val scheme = MsimeEngine.SCHEME_ZHUYIN
        override val panelOpen = false
        override var app: String? = null
        override val pageSize = 5
        override var page = 0
        var highlighted = 0
        var switched = false
        var discarded = 0
        val committed = mutableListOf<String>()

        override fun commit(text: String) {
            committed.add(text)
        }

        override fun commitPair(opening: String, closing: String) {
            committed.add("$opening|$closing")
        }

        override fun show(highlight: Int) {
            highlighted = highlight
            page = highlight / pageSize
        }

        override fun switchToEnglish() {
            switched = true
        }

        override fun discardComposition() {
            discarded++
        }

        override fun refresh() = Unit
        override fun keyed() = Unit
        override fun chose(index: Int) = Unit
        override fun closePanel() = Unit
        override fun toggle(shortcut: Shortcut) = false
        override fun punctuationLocked() = Unit
    }

    private val engine = ServiceHarness().engine.also { it.setScheme(MsimeEngine.SCHEME_ZHUYIN) }
    private val host = Host()
    private val controller = HardwareController(EngineHardwareTarget(engine, host)) {
        HardwareBindings.read(SettingsStore(application))
    }

    private fun press(keyCode: Int, char: Char? = null, shift: Boolean = false): Boolean {
        val handled = controller.onKeyDown(Stroke(keyCode, char, shift = shift), 0)
        controller.onKeyUp(keyCode, 0)
        return handled
    }

    private fun type(text: String) = text.forEach { assertTrue(press(KeyEvent.KEYCODE_UNKNOWN, it)) }

    private fun space() = press(KeyEvent.KEYCODE_SPACE, ' ')

    private val texts: List<String>
        get() = engine.candidates().map { it.text }

    @Test
    fun enterCommitsTheConversion() {
        type("su3cl3s")
        assertTrue(press(KeyEvent.KEYCODE_ENTER))
        assertEquals(listOf("你好"), host.committed)
        assertFalse(engine.composing())
    }

    @Test
    fun spaceOpensTheRevisionListOnTheFirstRevision() {
        type("su3cl3")
        assertTrue(space())
        assertEquals(1, host.highlighted)
        assertEquals(emptyList<String>(), host.committed)
        assertTrue(engine.composing())
    }

    @Test
    fun theHighlightStaysOnTheRevisions() {
        type("su3cl3")
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals(2, host.highlighted)
        press(KeyEvent.KEYCODE_DPAD_UP)
        press(KeyEvent.KEYCODE_DPAD_UP)
        assertEquals(1, host.highlighted)
    }

    @Test
    fun aNumberInTheOpenListRevisesWithoutCommitting() {
        type("su3cl3")
        space()
        val second = texts[2]
        assertTrue(press(KeyEvent.KEYCODE_2, '2'))
        assertEquals(emptyList<String>(), host.committed)
        assertTrue(press(KeyEvent.KEYCODE_ENTER))
        assertTrue(second in host.committed.single())
    }

    @Test
    fun aNumberBeyondTheOpenPageSelectsNothing() {
        type("u4")
        space()
        val before = engine.preedit()
        assertTrue(press(KeyEvent.KEYCODE_9, '9'))
        assertEquals(before, engine.preedit())
        assertEquals(1, host.highlighted)
    }

    @Test
    fun spaceInTheOpenListTakesTheHighlightedRevision() {
        type("su3cl3")
        space()
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        val picked = texts[2]
        assertTrue(space())
        assertEquals(emptyList<String>(), host.committed)
        press(KeyEvent.KEYCODE_ENTER)
        assertTrue(picked in host.committed.single())
    }

    @Test
    fun pagingTheListKeepsTheCompositionAndTurnsThePage() {
        type("u4")
        space()
        assertTrue(press(KeyEvent.KEYCODE_PAGE_DOWN))
        assertEquals(5, host.highlighted)
        assertTrue(press(KeyEvent.KEYCODE_PAGE_UP))
        assertEquals(1, host.highlighted)
    }

    @Test
    fun escapeClosesTheListBeforeItClearsTheComposition() {
        type("su3cl3")
        space()
        assertTrue(press(KeyEvent.KEYCODE_ESCAPE))
        assertTrue(engine.composing())
        assertEquals(0, host.highlighted)
        assertTrue(press(KeyEvent.KEYCODE_ESCAPE))
        assertFalse(engine.composing())
        assertEquals(1, host.discarded)
    }

    @Test
    fun shiftLetterCommitsAndIsLeftToTheApp() {
        type("su3cl3")
        assertFalse(press(KeyEvent.KEYCODE_A, 'A', shift = true))
        assertEquals(listOf("你好"), host.committed)
    }

    @Test
    fun aKeyForTheAppDiscardsAnUnfinishedSyllableFromTheEditor() {
        type("s")
        assertFalse(press(KeyEvent.KEYCODE_A, 'A', shift = true))
        assertEquals(1, host.discarded)
        assertEquals(emptyList<String>(), host.committed)
        assertFalse(engine.composing())
    }

    @Test
    fun toneKeysWithNothingComposedGoToTheApp() {
        assertFalse(press(KeyEvent.KEYCODE_3, '3'))
        assertFalse(space())
        assertEquals(emptyList<String>(), host.committed)
    }

    @Test
    fun markKeysCommitFullWidthMarks() {
        assertTrue(press(KeyEvent.KEYCODE_COMMA, '<', shift = true))
        type("su3cl3")
        assertTrue(press(KeyEvent.KEYCODE_LEFT_BRACKET, '['))
        assertEquals(listOf("，", "你好「"), host.committed)
    }

    @Test
    fun escapeInAVimAppStillSwitchesToEnglish() {
        SettingsStore(application).setString("input.vim_mode_apps", "com.termux")
        host.app = "com.termux"
        assertFalse(press(KeyEvent.KEYCODE_ESCAPE))
        assertTrue(host.switched)
    }

    @Test
    fun aNumpadDigitIsNotAZhuyinKey() {
        type("su3")
        press(KeyEvent.KEYCODE_NUMPAD_5, '5')
        assertFalse("ㄓ" in engine.preedit())
    }

    @Test
    fun capsLockLeavesADigitToTheApp() {
        assertFalse(controller.onKeyDown(Stroke(KeyEvent.KEYCODE_1, '1', capsLock = true), 0))
        assertFalse(engine.composing())
    }

    @Test
    fun aNumberOnTheSecondPageRevisesWithTheFirstCellOfThatPage() {
        type("u4")
        space()
        press(KeyEvent.KEYCODE_PAGE_DOWN)
        val first = texts[5]
        assertTrue(press(KeyEvent.KEYCODE_1, '1'))
        assertTrue(press(KeyEvent.KEYCODE_ENTER))
        assertEquals(first, host.committed.single())
    }
}

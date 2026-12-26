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
class EngineHardwareTargetTest {
    private class Host : HardwareHost {
        override val ready = true
        override val direct = false
        override var mode = MsimeEngine.MODE_CHINESE
        override var scheme = MsimeEngine.SCHEME_QUANPIN
        override val panelOpen = false
        override val app: String? = null
        override val pageSize = 5
        override var page = 0
        val committed = mutableListOf<String>()

        override fun commit(text: String) {
            committed.add(text)
        }

        override fun commitPair(opening: String, closing: String) {
            committed.add("$opening|$closing")
        }

        override fun show(highlight: Int) {
            page = highlight / pageSize
        }

        override fun refresh() = Unit
        override fun keyed() = Unit
        override fun chose(index: Int) = Unit
        override fun discardComposition() = Unit
        override fun closePanel() = Unit
        override fun switchToEnglish() = Unit
        override fun toggle(shortcut: Shortcut) = false
        override fun punctuationLocked() = Unit
    }

    private val engine = ServiceHarness().engine
    private val host = Host()
    private val controller = HardwareController(EngineHardwareTarget(engine, host)) {
        HardwareBindings.read(SettingsStore(application))
    }

    private fun press(keyCode: Int, char: Char? = null, shift: Boolean = false): Boolean {
        val handled = controller.onKeyDown(Stroke(keyCode, char, shift = shift), 0)
        controller.onKeyUp(keyCode, 0)
        return handled
    }

    private fun type(text: String) = text.forEach { press(KeyEvent.KEYCODE_UNKNOWN, it) }

    @Test
    fun spaceCommitsTheFirstCandidateAndEnterTheTypedLetters() {
        type("nihao")
        press(KeyEvent.KEYCODE_SPACE)
        type("nihao")
        press(KeyEvent.KEYCODE_ENTER)
        assertEquals(listOf("你好", "nihao"), host.committed)
        assertFalse(engine.composing())
    }

    @Test
    fun aCommaCommitsTheHighlightedCandidateAndThenTheMark() {
        engine.setOption(MsimeEngine.OPT_CHINESE_PUNCTUATION, true)
        type("ni")
        val second = engine.candidates()[1].text
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        type("!")
        assertEquals(listOf(second, "！"), host.committed)
    }

    @Test
    fun englishModePunctuationStaysInTheApplication() {
        host.mode = MsimeEngine.MODE_ENGLISH
        assertFalse(press(KeyEvent.KEYCODE_COMMA, ','))
        assertEquals(emptyList<String>(), host.committed)
    }

    @Test
    fun shiftEnterCommitsTheFullPinyinOfAShuangpinComposition() {
        engine.setScheme(MsimeEngine.SCHEME_SHUANGPIN)
        host.scheme = MsimeEngine.SCHEME_SHUANGPIN
        type("nihc")
        press(KeyEvent.KEYCODE_ENTER, shift = true)
        assertEquals(listOf("nihao"), host.committed)
        assertFalse(engine.composing())
    }

    @Test
    fun aBracketCommitsOneCharacterOfTheWord() {
        type("zhongguo")
        press(KeyEvent.KEYCODE_UNKNOWN, ']')
        assertEquals(listOf("国"), host.committed)
    }

    private fun japanese() {
        engine.setMode(MsimeEngine.MODE_JAPANESE)
        host.mode = MsimeEngine.MODE_JAPANESE
    }

    @Test
    fun functionKeysCommitTheReadingInTheChosenJapaneseForm() {
        japanese()
        type("kana")
        press(KeyEvent.KEYCODE_F7)
        type("kana")
        press(KeyEvent.KEYCODE_F6)
        assertEquals(listOf("カナ", "かな"), host.committed)
        assertFalse(engine.composing())
    }

    @Test
    fun caretKeysEditInsideAJapaneseCompositionAndNeverReachTheApplication() {
        japanese()
        type("kana")
        assertTrue(press(KeyEvent.KEYCODE_DPAD_LEFT))
        assertTrue(press(KeyEvent.KEYCODE_FORWARD_DEL))
        assertTrue(press(KeyEvent.KEYCODE_FORWARD_DEL))
        assertTrue(press(KeyEvent.KEYCODE_DPAD_RIGHT))
        press(KeyEvent.KEYCODE_F6)
        assertEquals(listOf("か"), host.committed)
        assertFalse(press(KeyEvent.KEYCODE_DPAD_LEFT))
    }

    @Test
    fun aCharacterKeptHalfWidthCommitsTheWholeCompositionBeforeGoingToTheApplication() {
        type("nihaoma")
        val single = engine.candidates().indexOfFirst { it.text.length == 1 }
        assertTrue(single > 0)
        val chosen = engine.candidates()[single].text
        repeat(single) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        assertFalse(press(KeyEvent.KEYCODE_UNKNOWN, '£'))
        assertFalse(engine.composing())
        val committed = host.committed.joinToString("")
        assertEquals(chosen, committed.take(1))
        assertEquals(committed, 3, committed.length)
    }

    @Test
    fun theFirstCharacterOfAWordOutsideTheBasicPlaneIsCommittedWhole() {
        val rare = String(Character.toChars(0x20000))
        engine.addUserWord("ni'hao", rare + "好")
        type("nihao")
        val index = engine.candidates().indexOfFirst { it.text == rare + "好" }
        assertTrue(index >= 0)
        assertEquals(rare, engine.selectHan(index, false))
    }

    @Test
    fun escapeDropsTheComposition() {
        type("ni")
        press(KeyEvent.KEYCODE_ESCAPE)
        assertFalse(engine.composing())
        assertEquals(emptyList<String>(), host.committed)
    }
}

/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.KeyEvent
import app.msime.android.core.MsimeEngine
import app.msime.android.data.GlyphFilter
import app.msime.android.engine.Departure
import app.msime.android.engine.EngineScheme
import app.msime.android.engine.enterMode
import app.msime.android.engine.leave
import app.msime.android.engine.setQuanpinHelpcode
import app.msime.android.service.ServiceHarness
import app.msime.android.service.application
import app.msime.android.service.settingsPreferences
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EngineHardwareTargetTest {
    private class Host : HardwareHost {
        override val ready = true
        override val direct = false
        override var mode = MsimeEngine.MODE_CHINESE
        override var scheme = EngineScheme.QUANPIN
        override val panelOpen = false
        override val app: String? = null
        override var pageSize = 5
        override var page = 0
        override var jis = false
        val committed = mutableListOf<String>()

        override fun commit(text: String) {
            committed.add(text)
        }

        override fun punctuate(char: Char, literal: Boolean, highlight: Int) {
            committed.add("punctuate $char $literal $highlight")
        }

        override fun show(highlight: Int) {
            page = highlight / pageSize
        }

        override fun refresh() = Unit
        override fun closePanel() = Unit
        override fun switchToEnglish() = Unit
        override fun toggle(shortcut: Shortcut) = false
        override fun punctuationLocked() = Unit
        override fun literal(text: String) {
            committed.add(text)
        }

        override fun finish(highlight: Int) = Unit

        override fun keyed() = Unit
        override fun chose(index: Int) = Unit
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

    @Before
    fun drawEveryGlyph() {
        GlyphFilter.glyphs = { true }
    }

    @After
    fun askTheDeviceAgain() {
        GlyphFilter.glyphs = GlyphFilter.deviceGlyphs
    }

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
    fun aMarkIsHandedOverWithTheMovedHighlight() {
        type("ni")
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        type("!")
        assertEquals(listOf("punctuate ! false 1"), host.committed)
        assertTrue(engine.composing())
    }

    @Test
    fun enterEvaluatesAQuickModeInsteadOfCommittingWhatWasTyped() {
        engine.enterMode('V')
        type("1+2*3")
        press(KeyEvent.KEYCODE_ENTER)
        assertEquals(listOf("7"), host.committed)
    }

    @Test
    fun englishModePunctuationStaysInTheApplication() {
        host.mode = MsimeEngine.MODE_ENGLISH
        assertFalse(press(KeyEvent.KEYCODE_COMMA, ','))
        assertEquals(emptyList<String>(), host.committed)
    }

    @Test
    fun shiftEnterCommitsTheFullPinyinOfAShuangpinComposition() {
        engine.setScheme(EngineScheme.SHUANGPIN)
        host.scheme = EngineScheme.SHUANGPIN
        type("nihc")
        press(KeyEvent.KEYCODE_ENTER, shift = true)
        assertEquals(listOf("nihao"), host.committed)
        assertFalse(engine.composing())
    }

    private fun quoteSelectsTheThirdCandidate() = settingsPreferences().edit()
        .putBoolean(SettingKeys.InputSecondThirdSemicolonQuote.STORAGE, true)
        .commit()

    @Test
    fun anApostropheSelectsTheThirdCandidateOfAShuangpinComposition() {
        quoteSelectsTheThirdCandidate()
        engine.setScheme(EngineScheme.SHUANGPIN)
        host.scheme = EngineScheme.SHUANGPIN
        type("ni")
        val third = engine.candidates()[2].text
        press(KeyEvent.KEYCODE_APOSTROPHE, '\'')
        assertEquals(listOf(third), host.committed)
    }

    @Test
    fun anApostropheStaysASeparatorInAFullPinyinComposition() {
        quoteSelectsTheThirdCandidate()
        type("xi")
        press(KeyEvent.KEYCODE_APOSTROPHE, '\'')
        assertEquals("xi'", engine.raw())
        assertEquals(emptyList<String>(), host.committed)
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

    private fun helpcodes(table: String) {
        val file = File(application.cacheDir, "paged_codes.txt")
        file.writeText(table)
        engine.setQuanpinHelpcode(file.absolutePath)
        engine.setOptionByKey("helpcode.quanpin_helpcode", 1)
        engine.setOptionByKey("helpcode.paging_helpcode_minus_equal", 1)
    }

    @Test
    fun aLetterAfterPagingIsTakenAsTheHelpcodeOfTheCandidates() {
        type("ni")
        val wanted = engine.candidates().drop(1).first { it.text.length == 1 }.text
        engine.leave(Departure.CANCELLED)
        helpcodes("$wanted=zy\n")
        host.pageSize = 1
        type("ni")
        val all = engine.candidates().map { it.text }
        press(KeyEvent.KEYCODE_EQUALS, '=')
        press(KeyEvent.KEYCODE_Z, 'z')
        assertEquals(wanted, engine.candidates().first().text)
        press(KeyEvent.KEYCODE_EQUALS, '=')
        press(KeyEvent.KEYCODE_Y, 'y')
        assertEquals(listOf(wanted), engine.candidates().map { it.text })
        press(KeyEvent.KEYCODE_DEL)
        press(KeyEvent.KEYCODE_DEL)
        assertEquals(all, engine.candidates().map { it.text })
        assertEquals(emptyList<String>(), host.committed)
    }

    @Test
    fun escapeDropsTheComposition() {
        type("ni")
        press(KeyEvent.KEYCODE_ESCAPE)
        assertFalse(engine.composing())
        assertEquals(emptyList<String>(), host.committed)
    }

    private fun physical(scanCode: Int, shift: Boolean = false) {
        controller.onKeyDown(Stroke(KeyEvent.KEYCODE_UNKNOWN, 'x', shift = shift, scanCode = scanCode), 0)
        controller.onKeyUp(KeyEvent.KEYCODE_UNKNOWN, 0)
    }

    @Test
    fun jisKeysSpellKanaAndTheNumberRowSelectsNothing() {
        japanese()
        engine.setOptionByKey("input.japanese_schema", 1)
        host.jis = true
        physical(30)
        physical(16)
        physical(2)
        assertTrue(host.committed.isEmpty())
        press(KeyEvent.KEYCODE_ENTER)
        assertEquals(listOf("ちたぬ"), host.committed)
    }
}

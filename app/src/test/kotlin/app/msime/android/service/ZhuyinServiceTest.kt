/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.KeyEvent
import android.view.View
import app.msime.android.core.MsimeInputService
import app.msime.android.data.dataExecutor
import app.msime.android.data.statistics.StatisticsStore
import app.msime.android.ime.CandidateMenu
import app.msime.android.ime.HardwareController
import app.msime.android.ime.Stroke
import app.msime.android.keyboard.KeyAction
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ZhuyinServiceTest {
    @Before
    fun chooseZhuyin() {
        settingsPreferences().edit().putInt("chinese_scheme", SettingsStore.SCHEME_ZHUYIN).commit()
    }

    private fun ServiceHarness.zhuyin(keys: String) = keys.forEach { press(KeyAction.Zhuyin(it)) }

    private val sentEnter = "key ${KeyEvent.KEYCODE_ENTER}"

    @Test
    fun enterCommitsTheConvertedSyllablesAndDropsTheUnfinishedOne() {
        val keyboard = ServiceHarness()
        keyboard.zhuyin("su3cl")
        keyboard.press(KeyAction.Enter)
        assertEquals(listOf("你"), keyboard.committed)
        assertFalse(keyboard.engine.composing())
        assertFalse(sentEnter in keyboard.edits)
    }

    @Test
    fun aHardwareEnterCommitsTheSameTextAsTheSoftKey() {
        val keyboard = ServiceHarness()
        keyboard.zhuyin("su3cl")
        keyboard.service.onKeyDown(KeyEvent.KEYCODE_ENTER, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
        assertEquals(listOf("你"), keyboard.committed)
        assertFalse(keyboard.engine.composing())
    }

    @Test
    fun enterWithOnlyAnUnfinishedSyllableCancelsIt() {
        val keyboard = ServiceHarness()
        keyboard.zhuyin("s")
        keyboard.press(KeyAction.Enter)
        assertEquals(emptyList<String>(), keyboard.committed)
        assertEquals("setComposingText ", keyboard.edits.last())
        assertFalse(keyboard.engine.composing())
        assertFalse(sentEnter in keyboard.edits)
    }

    @Test
    fun enterWithNothingComposedStillReachesTheEditor() {
        val keyboard = ServiceHarness()
        keyboard.press(KeyAction.Enter)
        assertEquals(listOf(sentEnter), keyboard.edits.filter { it == sentEnter })
    }

    @Test
    fun aMarkWhileComposingCommitsTheShownConversionAndThenTheMark() {
        val keyboard = ServiceHarness()
        keyboard.zhuyin("su3cl3")
        val mark = keyboard.engine.punctuation(',')
        keyboard.press(KeyAction.Punctuation(','))
        assertEquals("你好$mark", keyboard.committed.joinToString(""))
    }

    @Test
    fun aMarkDropsAnUnfinishedSyllableThatWouldReadAsAWord() {
        val keyboard = ServiceHarness()
        keyboard.zhuyin("su3cl3g")
        val mark = keyboard.engine.punctuation(',')
        keyboard.press(KeyAction.Punctuation(','))
        assertEquals("你好$mark", keyboard.committed.joinToString(""))
        assertFalse(keyboard.engine.composing())
    }

    @Test
    fun aMarkAfterOnlyAnUnfinishedSyllableClearsTheCandidateStrip() {
        val keyboard = ServiceHarness()
        keyboard.zhuyin("g")
        keyboard.press(KeyAction.Punctuation(','))
        assertEquals(View.GONE, keyboard.candidateStrip.visibility)
    }

    @Test
    fun addingTheFirstToneWithSpaceIsNotCountedAsAPick() {
        settingsPreferences().edit().putBoolean("statistics.enabled", true).commit()
        val keyboard = ServiceHarness()
        keyboard.zhuyin("su3cl3g")
        keyboard.press(KeyAction.Space)
        val done = CountDownLatch(1)
        dataExecutor.execute { done.countDown() }
        check(done.await(10, TimeUnit.SECONDS))
        assertEquals(0L, StatisticsStore(application).read().days.sumOf { it.selections })
    }

    @Test
    fun aMarkDropsTheUnfinishedSyllable() {
        val keyboard = ServiceHarness()
        keyboard.zhuyin("su3cl")
        val mark = keyboard.engine.punctuation(',')
        keyboard.press(KeyAction.Punctuation(','))
        assertEquals("你$mark", keyboard.committed.joinToString(""))
    }

    @Test
    fun aHardwareEnterThatDropsALoneInitialTakesItOutOfTheEditor() {
        val keyboard = ServiceHarness()
        keyboard.zhuyin("s")
        keyboard.service.onKeyDown(KeyEvent.KEYCODE_ENTER, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))

        assertFalse(keyboard.engine.composing())
        assertEquals("", keyboard.screen)
    }

    @Test
    fun aPasteThatDropsALoneInitialAlsoClearsTheCandidateBar() {
        val keyboard = ServiceHarness()
        keyboard.zhuyin("s")
        val chip = MsimeInputService::class.java.getDeclaredField("preeditChip").apply { isAccessible = true }
            .get(keyboard.service) as View
        assertEquals(View.VISIBLE, chip.visibility)

        keyboard.input.paste("P")

        assertEquals(View.GONE, chip.visibility)
    }

    @Test
    fun theNumberPadDotDropsALoneInitialLikeTheMainKeyboard() {
        val keyboard = ServiceHarness()
        keyboard.zhuyin("s")
        val shift = KeyEvent.KEYCODE_SHIFT_LEFT
        keyboard.service.onKeyDown(shift, KeyEvent(KeyEvent.ACTION_DOWN, shift))
        val input = keyboard.service.privately("hardware")!!.privately("controller") as HardwareController
        input.onKeyDown(Stroke(KeyEvent.KEYCODE_NUMPAD_DOT, '.'), 0L)

        assertFalse(keyboard.engine.composing())
        assertFalse(keyboard.screen.contains('ㄋ'))
    }

    private fun ServiceHarness.hardware(code: Int) {
        service.onKeyDown(code, KeyEvent(KeyEvent.ACTION_DOWN, code))
        service.onKeyUp(code, KeyEvent(KeyEvent.ACTION_UP, code))
    }

    private fun ServiceHarness.pickTheThirdInTheOpenList(page: Int) {
        hardware(KeyEvent.KEYCODE_SPACE)
        repeat(page) { hardware(KeyEvent.KEYCODE_PAGE_DOWN) }
        assertEquals(page, candidateStrip.page)
        val start = candidateStrip.pages.startOf(page)
        val slot = if (page == 0) 3 else 2
        val labelled = engine.candidates()[start + slot].text
        assertEquals("3", candidateStrip.label(slot))
        assertNotEquals(labelled, engine.preedit())
        hardware(KeyEvent.KEYCODE_3)
        assertEquals(labelled, engine.preedit())
        assertEquals(emptyList<String>(), committed)
    }

    @Test
    fun theWordLabelledThreeInTheRevisionListIsTheOneThreePicks() {
        val keyboard = ServiceHarness()
        keyboard.zhuyin("u4")
        keyboard.hardware(KeyEvent.KEYCODE_SPACE)
        assertNull(keyboard.candidateStrip.label(0))
        keyboard.hardware(KeyEvent.KEYCODE_ESCAPE)
        keyboard.pickTheThirdInTheOpenList(0)
    }

    @Test
    fun theSecondPageOfTheRevisionListPicksTheWordLabelledThree() {
        val keyboard = ServiceHarness()
        keyboard.zhuyin("u4")
        keyboard.pickTheThirdInTheOpenList(1)
    }

    @Test
    fun theExpandedGridNumbersTheRevisionsAfterTheWholeConversion() {
        val keyboard = ServiceHarness()
        keyboard.zhuyin("u4")
        keyboard.service.onExpand()
        val labelled = keyboard.engine.candidates()[3].text
        assertNotEquals(labelled, keyboard.engine.preedit())
        keyboard.hardware(KeyEvent.KEYCODE_3)
        assertEquals(labelled, keyboard.engine.preedit())
    }

    @Test
    fun aDigitThatStartsAZhuyinSyllableBringsUpTheKeyboard() {
        val keyboard = ServiceHarness()
        keyboard.hardware(KeyEvent.KEYCODE_5)
        assertEquals(1, keyboard.window.requests)
    }

    @Test
    fun aZhuyinCandidateMenuOffersNoSingleCharacters() {
        settingsPreferences().edit().putBoolean(SettingKeys.InputWordToCharacter.STORAGE, true).commit()
        val keyboard = ServiceHarness()
        keyboard.zhuyin("su3cl3")
        val menu = keyboard.service.privately("candidateMenu") as CandidateMenu
        val labels = menu.items(1, keyboard.engine.candidates()[1].text, false).map { it.label }
        assertFalse(labels.toString(), "上屏首字" in labels || "上屏末字" in labels)
        assertTrue("复制" in labels)
    }

    private fun Any.privately(name: String): Any? =
        javaClass.getDeclaredField(name).apply { isAccessible = true }.get(this)
}

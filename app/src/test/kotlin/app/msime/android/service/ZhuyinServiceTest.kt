/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.KeyEvent
import android.view.View
import app.msime.android.core.MsimeInputService
import app.msime.android.ime.HardwareController
import app.msime.android.ime.Stroke
import app.msime.android.keyboard.KeyAction
import app.msime.android.settings.ChineseScheme
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        settingsPreferences().edit().putInt("chinese_scheme", ChineseScheme.ZHUYIN.stored).commit()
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

    private fun Any.privately(name: String): Any? =
        javaClass.getDeclaredField(name).apply { isAccessible = true }.get(this)
}

/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.app.Activity
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import app.msime.android.core.MsimeEngine
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayout
import app.msime.android.settings.SettingKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class KeyboardSwitcherServiceTest {
    private fun View.all(): List<View> = listOf(this) +
        (this as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { g.getChildAt(it).all() } }.orEmpty()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun ServiceHarness.putOnScreen() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        activity.setContentView(rootView)
        idle()
    }

    private fun ServiceHarness.relayout() {
        rootView.requestLayout()
        idle()
    }

    private fun ServiceHarness.tiles(): List<View> =
        menuPanel.all().filter { it.isClickable && it is ViewGroup && it.contentDescription != null }

    private fun ServiceHarness.tile(name: String): View =
        tiles().first { it.contentDescription.toString().substringBefore('，') == name }

    private fun ServiceHarness.names() = tiles().map { it.contentDescription.toString().substringBefore('，') }

    private fun ServiceHarness.openSwitcher() {
        openMenuPanel()
        tile("切换键盘").performClick()
        idle()
    }

    private fun ServiceHarness.switchTo(name: String) {
        openSwitcher()
        tile(name).performClick()
        idle()
    }

    private fun stored(key: String) = settingsPreferences().getInt(key, 0)

    private val type get() = stored(SettingKeys.AndroidKeyboardType.STORAGE)
    private val scheme get() = stored(SettingKeys.InputSchema.STORAGE)

    @Test
    fun theListHasEveryKeyboardAndMarksTheOneInUse() {
        val harness = ServiceHarness()
        harness.openSwitcher()
        assertEquals(listOf("26键", "九宫格", "14键", "18键", "小鹤双拼", "五笔", "注音", "手写"), harness.names())
        assertEquals(listOf("26键，当前"), harness.tiles().filter { it.isSelected }.map { it.contentDescription })
    }

    @Test
    fun choosingALayoutSwitchesAtOnceAndClosesTheList() {
        val harness = ServiceHarness()
        harness.switchTo("九宫格")
        assertEquals(1, type)
        assertSame(KeyboardLayout.NINE_KEY, harness.keyboardView.shownLayout)
        assertFalse(harness.menuPanel.isShown)
        harness.openSwitcher()
        assertEquals(listOf("九宫格，当前"), harness.tiles().filter { it.isSelected }.map { it.contentDescription })
    }

    @Test
    fun choosingASchemePutsItOnTheFullKeyboard() {
        val harness = ServiceHarness()
        harness.switchTo("九宫格")
        harness.switchTo("小鹤双拼")
        assertEquals(0, type)
        assertEquals(1, scheme)
        assertSame(KeyboardLayout.QWERTY, harness.keyboardView.shownLayout)
        harness.switchTo("26键")
        assertEquals(0, scheme)
    }

    @Test
    fun whatWasBeingTypedIsNotLost() {
        val harness = ServiceHarness()
        harness.type("ni")
        assertTrue(harness.engine.composing())
        harness.switchTo("九宫格")
        assertFalse(harness.engine.composing())
        assertEquals("ni", harness.screen)
    }

    @Test
    fun aLayoutKeepsEnglishAndASchemeLeavesIt() {
        val harness = ServiceHarness()
        harness.press(KeyAction.Language)
        assertEquals(MsimeEngine.MODE_ENGLISH, harness.languageMode)
        harness.switchTo("14键")
        assertEquals(MsimeEngine.MODE_ENGLISH, harness.languageMode)
        harness.switchTo("五笔")
        assertEquals(MsimeEngine.MODE_CHINESE, harness.languageMode)
    }

    @Test
    fun choosingAKeyboardInJapaneseReturnsToChinese() {
        settingsPreferences().edit().putBoolean("keybindings.toggle_japanese_ctrl_shift_r", true).commit()
        val harness = ServiceHarness()
        val meta = KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON
        val code = KeyEvent.KEYCODE_R
        harness.service.onKeyDown(code, KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, meta))
        harness.service.onKeyUp(code, KeyEvent(0, 0, KeyEvent.ACTION_UP, code, 0, meta))
        idle()
        assertEquals(MsimeEngine.MODE_JAPANESE, harness.languageMode)
        harness.press(KeyAction.Letter('a'))
        harness.switchTo("九宫格")
        assertEquals(MsimeEngine.MODE_CHINESE, harness.languageMode)
        assertEquals("あ", harness.screen)
    }

    @Test
    fun handwritingOpensItsPanelAndIsLeftOutWhenTurnedOff() {
        val harness = ServiceHarness()
        harness.switchTo("手写")
        assertEquals(0, type)
        assertFalse(harness.menuPanel.isShown)
        settingsPreferences().edit().putBoolean(SettingKeys.AndroidHandwritingEnabled.STORAGE, false).commit()
        val without = ServiceHarness()
        without.openSwitcher()
        assertFalse("手写" in without.names())
    }

    @Test
    fun backClosesTheList() {
        val harness = ServiceHarness()
        harness.openSwitcher()
        val back = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)
        assertTrue(harness.service.onKeyDown(KeyEvent.KEYCODE_BACK, back))
        assertFalse(harness.menuPanel.isShown)
        assertEquals(0, type)
    }

    @Test
    fun theButtonIsOffTheToolbarUntilAsked() {
        assertFalse("keyboard" in SettingKeys.AndroidToolbarItems.DEFAULT)
        assertFalse("resize" in SettingKeys.AndroidToolbarItems.DEFAULT)
        settingsPreferences().edit().putString(SettingKeys.AndroidToolbarItems.STORAGE, "keyboard").commit()
        val harness = ServiceHarness()
        harness.rootView.all().first { it.contentDescription?.toString() == "切换键盘" }.performClick()
        idle()
        assertTrue("九宫格" in harness.names())
    }
}

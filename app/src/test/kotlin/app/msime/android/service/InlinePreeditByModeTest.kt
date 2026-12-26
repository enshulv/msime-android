/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.KeyEvent
import app.msime.android.engine.enterMode
import app.msime.android.keyboard.KeyAction
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class InlinePreeditByModeTest {
    private fun shown(style: String?, compose: ServiceHarness.() -> Unit): String {
        val edit = settingsPreferences().edit().clear()
            .putBoolean("keybindings.toggle_japanese_ctrl_shift_r", true)
            .putBoolean("utility.r_mode", true)
        if (style != null) edit.putString("appearance.inline_preedit_style", style)
        edit.commit()
        val harness = ServiceHarness()
        harness.compose()
        val screen = harness.screen
        harness.service.onDestroy()
        return screen
    }

    private fun assertUnchangedByTheDefault(compose: ServiceHarness.() -> Unit) {
        val before = shown("pinyin", compose)
        assertEquals(before, shown(null, compose))
        assertEquals(before, shown("raw", compose))
    }

    private fun ServiceHarness.quick(mode: Char, text: String) {
        check(engine.enterMode(mode)) { "mode $mode refused" }
        text.forEach { press(KeyAction.Letter(it)) }
    }

    private fun ServiceHarness.key(code: Int, meta: Int = 0) {
        service.onKeyDown(code, KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, meta))
        service.onKeyUp(code, KeyEvent(0, 0, KeyEvent.ACTION_UP, code, 0, meta))
    }

    private fun ServiceHarness.toJapanese() = key(KeyEvent.KEYCODE_R, KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON)

    @Test
    fun englishKeepsItsCapitals() = assertUnchangedByTheDefault {
        press(KeyAction.Language)
        type("iPhone")
    }

    @Test
    fun temporaryEnglishShowsItsWord() = assertUnchangedByTheDefault { quick('Y', "ok") }

    @Test
    fun temporaryJapaneseShowsKana() = assertUnchangedByTheDefault { quick('R', "ka") }

    @Test
    fun japaneseShowsKana() = assertUnchangedByTheDefault {
        toJapanese()
        type("kanak")
    }

    @Test
    fun capitalsTypedIntoPinyinLookAsTheyDidBefore() {
        for (word in listOf("Mark", "maRk", "Yes", "iPhone", "nihaoV")) {
            val before = shown("pinyin") { type(word) }
            assertEquals(before.replace(" ", ""), shown(null) { type(word) })
            val committed = shown("pinyin") {
                type(word)
                press(KeyAction.Space)
            }
            assertEquals(
                committed,
                shown(null) {
                    type(word)
                    press(KeyAction.Space)
                }
            )
        }
    }
}

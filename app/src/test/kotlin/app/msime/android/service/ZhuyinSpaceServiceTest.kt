/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.KeyEvent
import app.msime.android.keyboard.KeyAction
import app.msime.android.settings.ChineseScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ZhuyinSpaceServiceTest {
    @Before
    fun chooseZhuyin() {
        settingsPreferences().edit().putInt("chinese_scheme", ChineseScheme.ZHUYIN.stored).commit()
    }

    private fun ServiceHarness.zhuyin(keys: String) = keys.forEach { press(KeyAction.Zhuyin(it)) }

    @Test
    fun aHardwareEnterCommitsTheSameTextAsTheSoftKey() {
        val keyboard = ServiceHarness()
        keyboard.zhuyin("su3cl")
        keyboard.service.onKeyDown(KeyEvent.KEYCODE_ENTER, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
        assertEquals(listOf("你"), keyboard.committed)
        assertFalse(keyboard.engine.composing())
    }
}

/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import app.msime.android.testing.permit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ClipboardCaptureTest {
    private val context = FakeContext()
    private val history = ClipboardHistory(context)
    private val settings = SettingsStore(context)
    private var allowed = true
    private val capture = ClipboardCapture(context, history, settings) { permit.takeIf { allowed } }

    @Before
    fun turnRecordingOn() {
        settings.setBool(SettingKeys.UtilityClipboardHistory.STORAGE, true)
    }

    @Test
    fun copiedTextIsRecorded() {
        assertTrue(capture.offer("复制的文字"))
        assertEquals(listOf("复制的文字"), history.entries())
    }

    @Test
    fun emptyOrDisallowedTextIsNotRecorded() {
        assertFalse(capture.offer(""))
        assertFalse(capture.offer(null))
        allowed = false
        assertFalse(capture.offer("密码"))
        assertEquals(emptyList<String>(), history.entries())
    }

    @Test
    fun turningRecordingOffStopsItImmediately() {
        settings.setBool(SettingKeys.UtilityClipboardHistory.STORAGE, false)
        assertFalse(capture.offer("关掉之后复制的"))
        assertEquals(emptyList<String>(), history.entries())
        settings.setBool(SettingKeys.UtilityClipboardHistory.STORAGE, true)
        assertTrue(capture.offer("重新打开"))
        assertEquals(listOf("重新打开"), history.entries())
    }

    @Test
    fun contentTheSourceMarkedSensitiveIsNotRecorded() {
        assertFalse(capture.offer("一次性验证码", markedSensitive = true))
        assertEquals(emptyList<String>(), history.entries())
    }
}

/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.text.InputType
import android.view.View
import app.msime.android.R
import app.msime.android.core.MsimeInputService
import app.msime.android.keyboard.KeyAction
import app.msime.android.panels.ToolbarView
import app.msime.android.settings.SettingKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VoiceServiceTest {
    private fun ServiceHarness.toolbar(): ToolbarView = MsimeInputService::class.java
        .getDeclaredField("rootView")
        .also { it.isAccessible = true }
        .get(service)
        .let { (it as View).findViewById(R.id.toolbar) }

    private fun ServiceHarness.buttons(): List<View> =
        toolbar().let { bar -> (0 until bar.childCount).map(bar::getChildAt) }

    private fun ServiceHarness.microphoneShown(): Boolean = buttons().any {
        it.contentDescription == application.getString(R.string.voice_mic) && it.visibility == View.VISIBLE
    }

    private fun switchVoiceOn() {
        settingsPreferences().edit().putBoolean(SettingKeys.VoiceInputVoiceInput.STORAGE, true).commit()
    }

    @Test
    fun theToolbarHasNoMicrophoneUntilVoiceInputIsOn() {
        assertFalse(ServiceHarness().microphoneShown())
    }

    @Test
    fun theMicrophoneIsTheLastButtonAndEditingTheToolbarKeepsItThere() {
        switchVoiceOn()
        val keyboard = ServiceHarness()
        assertTrue(keyboard.microphoneShown())
        settingsPreferences().edit().putString("android.toolbar_items", "hide,width").commit()
        keyboard.service.onStartInputView(keyboard.service.currentInputEditorInfo, false)
        val names = keyboard.buttons().map { it.contentDescription.toString() }
        assertEquals(4, names.size)
        assertEquals(application.getString(R.string.voice_mic), names.last())
        assertTrue(keyboard.microphoneShown())
    }

    @Test
    fun aPasswordFieldHidesTheMicrophone() {
        switchVoiceOn()
        val password = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        assertFalse(ServiceHarness(password).microphoneShown())
    }

    @Test
    fun composingHidesTheMicrophoneUntilTheWordIsCommitted() {
        switchVoiceOn()
        val keyboard = ServiceHarness()
        keyboard.type("ni")
        assertFalse(keyboard.microphoneShown())
        keyboard.press(KeyAction.Space)
        assertTrue(keyboard.microphoneShown())
    }
}

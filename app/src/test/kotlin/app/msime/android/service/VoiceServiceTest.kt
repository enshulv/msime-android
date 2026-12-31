/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import app.msime.android.keyboard.KeyAction
import app.msime.android.panels.ToolbarView
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingPage
import app.msime.android.settings.SettingsActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VoiceServiceTest {
    private fun ServiceHarness.toolbar(): ToolbarView = rootView.findViewById(R.id.toolbar)

    private fun ServiceHarness.buttons(): List<View> =
        toolbar().let { bar -> (0 until bar.childCount).map(bar::getChildAt) }

    private fun ServiceHarness.microphoneShown(): Boolean = buttons().any {
        it.contentDescription == application.getString(R.string.voice_mic) && it.visibility == View.VISIBLE
    }

    private fun switchVoiceOn() {
        settingsPreferences().edit().putBoolean(SettingKeys.VoiceInputVoiceInput.STORAGE, true).commit()
    }

    @Test
    fun switchingVoiceInputOffTakesTheMicrophoneAway() {
        settingsPreferences().edit().putBoolean(SettingKeys.VoiceInputVoiceInput.STORAGE, false).commit()
        assertFalse(ServiceHarness().microphoneShown())
    }

    @Test
    fun beforeAnyChoiceTheMicrophoneLeadsToTheVoiceSettingsAndAsksForNothing() {
        val keyboard = ServiceHarness()
        assertTrue(keyboard.microphoneShown())

        keyboard.buttons().single { it.contentDescription == application.getString(R.string.voice_mic) }
            .performClick()
        assertNull(shadowOf(RuntimeEnvironment.getApplication()).peekNextStartedActivity())
        fun views(view: View): Sequence<View> = sequence {
            yield(view)
            if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(views(view.getChildAt(i)))
        }
        views(keyboard.rootView).filterIsInstance<TextView>()
            .single { it.text.toString() == application.getString(R.string.voice_turn_on) }
            .performClick()

        val opened = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        assertEquals(SettingsActivity::class.java.name, opened.component?.className)
        assertEquals(SettingPage.VOICE.name, opened.getStringExtra(SettingsActivity.EXTRA_PAGE))
        assertNull(shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity)
        assertNull(settingsPreferences().all[SettingKeys.VoiceInputVoiceInput.STORAGE])
    }

    @Test
    fun theMicrophoneIsTheLastButtonAndEditingTheToolbarKeepsItThere() {
        switchVoiceOn()
        val keyboard = ServiceHarness()
        assertTrue(keyboard.microphoneShown())
        settingsPreferences().edit().putString(SettingKeys.AndroidToolbarItems.STORAGE, "hide,width").commit()
        keyboard.service.onStartInputView(keyboard.service.currentInputEditorInfo, false)
        val names = keyboard.buttons().map { it.contentDescription.toString() }
        assertEquals(5, names.size)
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

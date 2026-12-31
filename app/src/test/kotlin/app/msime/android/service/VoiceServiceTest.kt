/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import android.widget.TextView
import app.msime.android.R
import app.msime.android.keyboard.KeyAction
import app.msime.android.settings.SettingKeys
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

private const val ID_SEARCH_LIMIT = 20_000

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class VoiceServiceTest {
    private fun ServiceHarness.spaceNode(): Pair<Int, AccessibilityNodeInfo> {
        val view: View = keyboardView
        view.measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.AT_MOST)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val provider = view.accessibilityNodeProvider
        provider.createAccessibilityNodeInfo(AccessibilityNodeProvider.HOST_VIEW_ID)
        return (0 until ID_SEARCH_LIMIT).firstNotNullOf { id ->
            provider.createAccessibilityNodeInfo(id)
                ?.takeIf { it.contentDescription.startsWith("空格") }
                ?.let { id to it }
        }
    }

    private fun ServiceHarness.offered(): String? = spaceNode().second.actionList
        .single { it.id == AccessibilityNodeInfo.ACTION_LONG_CLICK }
        .label?.toString()

    private fun ServiceHarness.talk() {
        val space = spaceNode().first
        keyboardView.accessibilityNodeProvider.performAction(space, AccessibilityNodeInfo.ACTION_LONG_CLICK, null)
    }

    private fun switchVoiceOn() {
        settingsPreferences().edit().putBoolean(SettingKeys.VoiceInputVoiceInput.STORAGE, true).commit()
    }

    @Test
    fun switchingVoiceInputOffTakesTheMicrophoneOffTheSpaceBar() {
        settingsPreferences().edit().putBoolean(SettingKeys.VoiceInputVoiceInput.STORAGE, false).commit()
        val keyboard = ServiceHarness()
        assertFalse(keyboard.keyboardView.talksOnSpace)
        assertNull(keyboard.offered())
    }

    @Test
    fun beforeAnyChoiceTheSpaceBarLeadsToTheVoiceSettingsAndAsksForNothing() {
        val keyboard = ServiceHarness()
        assertTrue(keyboard.keyboardView.talksOnSpace)
        assertEquals("语音输入", keyboard.offered())

        keyboard.talk()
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
        assertEquals("voice", opened.getStringExtra(SettingsActivity.EXTRA_DESIGN_PAGE))
        assertNull(shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity)
        assertNull(settingsPreferences().all[SettingKeys.VoiceInputVoiceInput.STORAGE])
    }

    @Test
    fun aPasswordFieldHidesTheMicrophone() {
        switchVoiceOn()
        val password = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        assertFalse(ServiceHarness(password).keyboardView.talksOnSpace)
    }

    @Test
    fun composingLeavesTheMicrophoneWhereItIs() {
        switchVoiceOn()
        val keyboard = ServiceHarness()
        keyboard.type("ni")
        assertTrue(keyboard.keyboardView.talksOnSpace)
        keyboard.press(KeyAction.Space)
        assertTrue(keyboard.keyboardView.talksOnSpace)
    }
}

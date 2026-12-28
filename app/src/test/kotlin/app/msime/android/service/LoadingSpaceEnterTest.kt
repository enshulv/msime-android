/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.inputmethodservice.InputMethodService
import android.os.Looper
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import app.msime.android.core.AssetInstaller
import app.msime.android.keyboard.KeyAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val PASSWORD = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
class LoadingSpaceEnterTest {
    private fun whileLoading(
        inputType: Int = InputType.TYPE_CLASS_TEXT,
        keys: ServiceHarness.() -> Unit
    ): ServiceHarness {
        lateinit var harness: ServiceHarness
        synchronized(AssetInstaller) {
            harness = ServiceHarness(inputType, awaitLoad = false)
            harness.keys()
        }
        return harness
    }

    private fun ServiceHarness.loaded(): ServiceHarness {
        var waited = 0
        while (!load.ready) {
            check(waited++ < 600) { "engine did not load" }
            Thread.sleep(50)
            shadowOf(Looper.getMainLooper()).idle()
        }
        shadowOf(Looper.getMainLooper()).idle()
        return this
    }

    private fun ServiceHarness.entered() = "key ${KeyEvent.KEYCODE_ENTER}" in edits

    @Test
    fun withNothingWaitingASpaceGoesStraightIntoTheField() {
        whileLoading {
            press(KeyAction.Space)
            assertEquals(" ", screen)
        }
    }

    @Test
    fun withNothingWaitingEnterGoesStraightToTheField() {
        whileLoading {
            press(KeyAction.Enter)
            assertTrue(edits.toString(), entered())
        }
    }

    @Test
    fun aSpaceAfterWaitingLettersPicksTheFirstCandidateOnceLoaded() {
        val harness = whileLoading {
            type("ni")
            press(KeyAction.Space)
            assertEquals("", screen)
        }.loaded()

        assertEquals("你", harness.screen)
    }

    @Test
    fun enterAfterWaitingLettersActsOnceLoadedAsItDoesWhenTyped() {
        val usual = ServiceHarness()
        usual.type("ni")
        usual.press(KeyAction.Enter)
        val expected = usual.screen
        usual.retire()

        val harness = whileLoading {
            type("ni")
            press(KeyAction.Enter)
            assertFalse(edits.toString(), entered())
        }.loaded()

        assertEquals(expected, harness.screen)
        assertFalse(harness.edits.toString(), harness.entered())
    }

    @Test
    fun aWaitingEnterIsDroppedOnceTheFieldHasLostFocus() {
        val harness = whileLoading {
            type("ni")
            press(KeyAction.Enter)
            service.onFinishInput()
            InputMethodService::class.java.getDeclaredField("mInputStarted").apply { isAccessible = true }
                .set(service, false)
        }.loaded()

        assertFalse(harness.edits.toString(), harness.entered())
    }

    @Test
    fun aWaitingEnterIsNotSentToAnotherField() {
        val harness = whileLoading {
            type("ni")
            press(KeyAction.Enter)
            service.onStartInput(EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT }, false)
            InputMethodService::class.java.getDeclaredField("mInputEditorInfo").apply { isAccessible = true }
                .set(service, EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT })
        }.loaded()

        assertFalse(harness.edits.toString(), harness.entered())
    }

    @Test
    fun aPasswordFieldTakesTheSpaceButNotEnter() {
        whileLoading(PASSWORD) {
            type("ab")
            press(KeyAction.Enter)
            assertFalse(edits.toString(), entered())
            press(KeyAction.Space)
            assertEquals(" ", screen)
        }
    }
}

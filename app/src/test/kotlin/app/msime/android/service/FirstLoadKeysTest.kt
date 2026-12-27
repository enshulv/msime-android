/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.os.Looper
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import app.msime.android.core.AssetInstaller
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
class FirstLoadKeysTest {
    private fun awaitTheLoader() =
        Thread.getAllStackTraces().keys.filter { it.name == "msime-init" }.forEach { it.join(30_000) }

    private fun preparedButNotYetShown(keys: ServiceHarness.() -> Unit): ServiceHarness {
        lateinit var harness: ServiceHarness
        synchronized(AssetInstaller) {
            harness = ServiceHarness(awaitLoad = false)
            harness.type("n")
        }
        awaitTheLoader()
        harness.keys()
        shadowOf(Looper.getMainLooper()).idle()
        return harness
    }

    @Test
    fun aLetterTappedBeforeThePreferencesAreInFollowsTheHeldOnes() {
        val harness = preparedButNotYetShown { type("i") }
        assertEquals("ni", harness.engine.raw())
    }

    @Test
    fun aHardwareLetterBeforeThePreferencesAreInGoesToTheApplication() {
        val harness = preparedButNotYetShown {
            assertFalse(service.onKeyDown(KeyEvent.KEYCODE_I, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_I)))
        }
        assertEquals("n", harness.engine.raw())
    }

    @Test
    fun lettersTypedDuringTheLoadStayWhenTheKeyboardIsShownAgain() {
        lateinit var harness: ServiceHarness
        synchronized(AssetInstaller) {
            harness = ServiceHarness(awaitLoad = false)
            harness.type("ni")
            harness.service.onFinishInputView(false)
        }
        awaitTheLoader()
        shadowOf(Looper.getMainLooper()).idle()
        harness.service.onStartInputView(EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT }, false)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("ni", harness.screen)
        harness.type("a")
        assertEquals("nia", harness.screen)
    }
}

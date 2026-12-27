/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import app.msime.android.R
import app.msime.android.keyboard.KeyboardView
import app.msime.android.skin.Look
import app.msime.android.skin.SkinChoice
import app.msime.android.skin.SkinDesign
import app.msime.android.skin.SkinLibrary
import app.msime.android.skin.paint.Backdrop
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SkinServiceTest {
    private val context get() = RuntimeEnvironment.getApplication()

    private fun choose(design: SkinDesign) {
        val id = checkNotNull(SkinLibrary.of(context).save("测试", design))
        SkinChoice.of(context).choose(false, Look.Design(id, design))
        shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
    }

    @Test
    fun changingTheSkinRepaintsTheKeysAndTheSurfaceBehindThem() {
        val first = SkinDesign(accent = 0x112233)
        val second = SkinDesign(accent = 0x445566)
        choose(first)
        val harness = ServiceHarness()
        val root = harness.rootView
        fun worn() = root.findViewById<KeyboardView>(R.id.keyboard_view).skinDesign to
            (root.findViewById<View>(R.id.one_handed_frame).background as Backdrop).design

        assertEquals(first to first, worn())
        choose(second)
        harness.service.onStartInputView(EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT }, false)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(second to second, worn())
    }
}

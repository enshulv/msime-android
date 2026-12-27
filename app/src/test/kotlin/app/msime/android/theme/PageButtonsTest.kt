/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.theme

import android.os.Looper
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import app.msime.android.online.AiAccountActivity
import com.google.android.material.R as MaterialR
import com.google.android.material.button.MaterialButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private fun buttons(view: View): List<Button> = when (view) {
    is Button -> listOf(view)
    is ViewGroup -> (0 until view.childCount).flatMap { buttons(view.getChildAt(it)) }
    else -> emptyList()
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class PageButtonsTest {
    private val activity = Robolectric.buildActivity(AiAccountActivity::class.java).setup().get()
        .also { shadowOf(Looper.getMainLooper()).idle() }

    private fun themed(attr: Int) = TypedValue().also { activity.theme.resolveAttribute(attr, it, true) }.data

    private fun tagged(tag: String) = activity.window.decorView.findViewWithTag<Button>(tag)

    private fun fill(tag: String) = tagged(tag).let {
        (it as MaterialButton).backgroundTintList!!.getColorForState(it.drawableState, 0)
    }

    @Test
    fun theAiAccountPageUsesTheButtonsOfTheApp() {
        val content = activity.window.decorView.findViewById<View>(android.R.id.content)
        val found = buttons(content).filter { it.tag != null }

        assertTrue(found.isNotEmpty())
        assertTrue(found.all { it is MaterialButton })
    }

    @Test
    fun onlySavingIsFilledAndRemovingIsMarked() {
        val filled = themed(androidx.appcompat.R.attr.colorPrimary)

        assertEquals(filled, fill("save"))
        assertNotEquals(filled, fill("test"))
        for (tag in listOf("clear_token", "remove")) {
            assertNotEquals(filled, fill(tag))
            assertEquals(themed(MaterialR.attr.colorError), tagged(tag).currentTextColor)
        }
    }
}

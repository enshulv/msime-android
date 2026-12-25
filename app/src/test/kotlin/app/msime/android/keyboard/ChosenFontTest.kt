/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChosenFontTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    private fun typeface(view: View): Typeface {
        val field = view.javaClass.getDeclaredField("textPaint")
        field.isAccessible = true
        return (field.get(view) as Paint).typeface
    }

    private fun followsTheChoice(view: View, refresh: () -> Unit) {
        assertNotSame(Typeface.DEFAULT, typeface(view))
        SettingsStore(context).setString("appearance.font", "system")
        refresh()
        assertSame(Typeface.DEFAULT, typeface(view))
        SettingsStore(context).raw().edit().remove("appearance.font").commit()
    }

    @Test
    fun theCandidateStripTakesANewFontWhenItRefreshes() {
        val view = CandidateView(context)
        followsTheChoice(view, view::refreshColors)
    }

    @Test
    fun theExpandedGridTakesANewFontWhenItRefreshes() {
        val view = ExpandedCandidateView(context)
        followsTheChoice(view, view::refreshColors)
    }

    @Test
    fun theKeyboardTakesANewFontWhenItRefreshes() {
        val view = KeyboardView(context)
        followsTheChoice(view, view::refreshColors)
    }
}

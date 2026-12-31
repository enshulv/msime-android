/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import app.msime.android.R
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w390dp-h848dp-mdpi")
class KeyLetterCaseTest {
    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }

    private fun texts(layout: KeyboardLayout): List<String> {
        val view = KeyboardView(context)
        view.setLayout(layout)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(390, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val drawn = ArrayList<String>()
        view.draw(object : Canvas(Bitmap.createBitmap(390, view.measuredHeight, Bitmap.Config.ARGB_8888)) {
            override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                drawn.add(text)
            }
        })
        return drawn
    }

    private fun put(key: String, value: String) = SettingsStore(context).setString(key, value)

    @Test
    fun letterKeysAreLowercaseUntilAskedOtherwise() {
        assertTrue("q" in texts(KeyboardLayout.QWERTY))
        assertTrue("qw" in texts(KeyboardLayout.FOURTEEN_KEY))

        put(SettingKeys.AndroidLetterKeyCase.STORAGE, "upper")

        val letters = texts(KeyboardLayout.QWERTY)
        assertTrue("$letters", "Q" in letters && "q" !in letters)
        assertTrue("QW" in texts(KeyboardLayout.FOURTEEN_KEY))
        assertTrue("WE" in texts(KeyboardLayout.EIGHTEEN_KEY))
        assertTrue("ABC" in texts(KeyboardLayout.NINE_KEY))
    }

    @Test
    fun theNineKeyHasItsOwnChoice() {
        assertTrue("ABC" in texts(KeyboardLayout.NINE_KEY))

        put(SettingKeys.AndroidNineKeyLetterCase.STORAGE, "lower")

        val nine = texts(KeyboardLayout.NINE_KEY)
        assertTrue("$nine", "abc" in nine && "ABC" !in nine)
        assertTrue("q" in texts(KeyboardLayout.QWERTY))
    }
}

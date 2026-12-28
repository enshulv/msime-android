/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w390dp-h848dp-mdpi")
class KeyCornerHintsTest {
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

    private fun show() {
        SettingsStore(context).setBool(SettingKeys.AndroidKeyCornerHints.STORAGE, true)
    }

    private fun digits(layout: KeyboardLayout) = texts(layout).filter { it.length == 1 && it[0].isDigit() }

    @Test
    fun letterKeysCarryNoSymbolUntilAsked() {
        assertEquals(emptyList<String>(), digits(KeyboardLayout.QWERTY))
        assertTrue("q" in texts(KeyboardLayout.QWERTY))

        show()

        assertEquals(10, digits(KeyboardLayout.QWERTY).size)
    }

    @Test
    fun theNineKeyKeepsItsNumbers() {
        val before = texts(KeyboardLayout.NINE_KEY)

        show()

        assertEquals(before, texts(KeyboardLayout.NINE_KEY))
        assertTrue("$before", "2" in before && "9" in before)
    }
}

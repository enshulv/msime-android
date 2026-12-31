/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import app.msime.android.R
import app.msime.android.theme.ThemeManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
class KeyFaceFontScaleTest {
    private data class Face(val size: Float, val typeface: Typeface?)

    private fun sizes(fontScale: Float): Map<String, Float> = faces(fontScale).mapValues { it.value.size }

    private fun faces(fontScale: Float, layout: KeyboardLayout = KeyboardLayout.QWERTY): Map<String, Face> {
        RuntimeEnvironment.setFontScale(fontScale)
        val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }
        val view = KeyboardView(context)
        view.setLayout(layout)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val drawn = HashMap<String, Face>()
        view.draw(
            object : Canvas() {
                override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                    drawn[text] = Face(paint.textSize, paint.typeface)
                }
            }
        )
        return drawn
    }

    @Test
    fun theFullStopIsAsSmallAsTheCommaUnderTheFace() {
        assertEquals(listOf(18f, 18f), listOf("。", "，").map(sizes(1f)::getValue))
    }

    @Test
    fun theWordsOnFunctionKeysAreSmallAndHeavierThanTheLetters() {
        val context = RuntimeEnvironment.getApplication()
        val medium = ThemeManager.keyboardTypeface(context, true)
        val regular = ThemeManager.keyboardTypeface(context, false)
        val letters = faces(1f)
        assertSame(regular, letters.getValue("w").typeface)
        assertEquals(Face(16f, medium), letters.getValue("?123"))

        val page = faces(1f, KeyboardLayout.NUMBER_PAGE)
        assertEquals(Face(16f, medium), page.getValue("123"))
        for (word in listOf("字母", "符", "锁定")) assertEquals(word, Face(15f, medium), page.getValue(word))
    }

    @Test
    fun digitsAndMarksWithKeysOfTheirOwnShareASizeJustUnderTheLetters() {
        val page = faces(1f, KeyboardLayout.NUMBER_PAGE)
        assertEquals(listOf(24f, 24f, 24f, 24f, 24f), listOf("1", "0", "#", "?", "%").map { page.getValue(it).size })
    }

    @Test
    fun keyFacesStopGrowingBeforeTheyFillTheKey() {
        assertEquals(26f, sizes(1f).getValue("w"), 0.1f)
        assertEquals(28.6f, sizes(1.3f).getValue("w"), 0.1f)
        assertEquals(28.6f, sizes(2f).getValue("w"), 0.1f)
    }
}

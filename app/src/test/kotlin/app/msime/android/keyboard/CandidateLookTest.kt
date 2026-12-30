/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import androidx.core.graphics.ColorUtils
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.theme.ThemeManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val WIDTH = 390
private const val HEIGHT = 44

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w390dp-h848dp-mdpi")
class CandidateLookTest {
    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }

    private class Recording(bitmap: Bitmap) : Canvas(bitmap) {
        val colors = HashMap<String, Int>()
        var lines = 0

        override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
            colors[text] = paint.color
        }

        override fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, paint: Paint) {
            lines++
        }
    }

    private fun drawn(): Recording {
        val view = CandidateView(context)
        view.setCandidates(
            "ce",
            listOf("测试", "侧室").mapIndexed { index, word ->
                MsimeEngine.Candidate(word, "", "test", index)
            }
        )
        view.measure(
            View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, WIDTH, HEIGHT)
        return Recording(Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)).also { view.draw(it) }
    }

    private fun assertTheFirstWordWearsTheThemeColour() {
        val palette = ThemeManager.keyboardPalette(context)
        val colors = drawn().colors

        assertEquals(palette.activeBackground, colors.getValue("测试"))
        assertEquals(palette.candidateText, colors.getValue("侧室"))
        assertTrue(ColorUtils.calculateContrast(colors.getValue("测试"), palette.barColor) >= 4.5)
    }

    @Test
    fun theFirstCandidateWearsThePrimaryColour() = assertTheFirstWordWearsTheThemeColour()

    @Test
    @Config(qualifiers = "+night")
    fun theFirstCandidateWearsThePrimaryColourInTheDark() = assertTheFirstWordWearsTheThemeColour()

    @Test
    fun candidatesAreNotRuledApart() = assertEquals(0, drawn().lines)
}

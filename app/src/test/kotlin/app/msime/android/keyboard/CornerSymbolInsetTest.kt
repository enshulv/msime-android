/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import app.msime.android.R
import app.msime.android.skin.KeyShape
import app.msime.android.skin.Look
import app.msime.android.skin.SkinChoice
import app.msime.android.skin.SkinDesign
import app.msime.android.skin.SkinLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowPaint

private const val ADVANCE = 11f
private val INK = mapOf("@" to 11, "“" to 10, "、" to 5, "（" to 3)

@Implements(Paint::class)
class InkOfItsOwnWidth : ShadowPaint() {
    @Implementation
    fun getTextBounds(text: String, start: Int, end: Int, bounds: Rect) = bounds.set(1, -8, 1 + (INK[text] ?: 6), 0)

    @Implementation
    override fun measureText(text: String): Float = ADVANCE
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi", shadows = [InkOfItsOwnWidth::class])
class CornerSymbolInsetTest {
    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }
    private val view by lazy { KeyboardView(context) }

    @Suppress("UNCHECKED_CAST")
    private fun faceOf(letter: String): RectF {
        fun <T> field(name: String) =
            KeyboardView::class.java.getDeclaredField(name).also { it.isAccessible = true }.get(view) as T
        val key = field<List<List<KeyboardLayouts.Key>>>("rows").flatten().single { it.label == letter }
        val find = KeyboardView::class.java.getDeclaredMethod("findRect", KeyboardLayouts.Key::class.java)
        return find.also { it.isAccessible = true }.invoke(view, key) as RectF
    }

    @Test
    fun everyCornerSymbolKeepsTheSameDistanceFromTheRightEdgeOfItsKey() = assertEverySymbolIsInset(4.99f..5.01f)

    @Test
    fun aSkinKeepsOneDistanceTooAndOnlyMovesInAsFarAsItsRoundedCornersNeed() {
        val design = SkinDesign(
            background = 0x000000,
            keyBackground = 0xFF0000,
            keyForeground = 0xFFFFFF,
            accent = 0x00FF00,
            actionBackground = 0x0000FF,
            keyShape = KeyShape.ROUNDED
        )
        val id = checkNotNull(SkinLibrary.of(context).save("测试", design))
        SkinChoice.of(context).choose(false, Look.Design(id, design))
        assertEverySymbolIsInset(5f..7f, tolerance = 1f)
        assertEquals(design, view.skinDesign)
    }

    private fun assertEverySymbolIsInset(insets: ClosedFloatingPointRange<Float>, tolerance: Float = 0.01f) {
        view.setLayout(KeyboardLayout.QWERTY)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val right = HashMap<String, Float>()
        val letters = HashMap<String, Float>()
        view.draw(
            object : Canvas() {
                override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                    val inkEnd = x - paint.measureText(text) / 2f + 1 + (INK[text] ?: 6)
                    if (paint.textSize < 12f) right[text] = inkEnd else letters[text] = x
                }
            }
        )
        val gaps = mapOf("1" to "q", "@" to "a", "“" to "x", "、" to "c", "（" to "k")
            .mapValues { (symbol, letter) -> right.getValue(symbol) - letters.getValue(letter) }

        val inset = faceOf("q").width() / 2f - gaps.getValue("1")
        gaps.forEach { (symbol, gap) -> assertEquals(symbol, gaps.getValue("1"), gap, tolerance) }
        assertTrue("$inset", inset in insets)
    }
}

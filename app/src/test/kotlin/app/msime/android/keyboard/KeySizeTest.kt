/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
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

private const val WIDTH = 411
private const val SLACK = 0.01f
private const val WIDE_GLYPH = 0.95
private const val GLYPH = 0.6
private const val GLYPH_ASCENT = 0.8f
private val LAYOUTS = listOf(
    KeyboardLayout.QWERTY,
    KeyboardLayout.NINE_KEY,
    KeyboardLayout.EIGHTEEN_KEY,
    KeyboardLayout.NUMBERS,
    KeyboardLayout.NUMBER_GRID
)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
class KeySizeTest {
    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }

    private class Drawn(val faces: List<List<RectF>>, val sizes: Map<String, Float>, val height: Int)

    private fun put(key: String, value: Int) = SettingsStore(context).setInt(key, value)

    private fun drawn(layout: KeyboardLayout = KeyboardLayout.QWERTY): Drawn {
        val view = KeyboardView(context)
        view.setLayout(layout)
        return drawn(view)
    }

    private fun estimated(paint: Paint, text: String, ink: Rect): Float {
        val wide = paint.textSize * text.sumOf { if (it == 'W' || it == 'M') WIDE_GLYPH else GLYPH }.toFloat()
        ink.set(0, (-paint.textSize * GLYPH_ASCENT).toInt(), wide.toInt(), 0)
        return wide
    }

    private fun drawn(view: KeyboardView): Drawn {
        view.gauge = ::estimated
        view.measure(
            View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val sizes = HashMap<String, Float>()
        view.draw(object : Canvas(Bitmap.createBitmap(WIDTH, view.measuredHeight, Bitmap.Config.ARGB_8888)) {
            override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                sizes[text] = paint.textSize
            }
        })
        val cells = KeyboardView::class.java.getDeclaredField("keyRects").also { it.isAccessible = true }
        val face = KeyboardView::class.java
            .getDeclaredMethod("faceRect", RectF::class.java, RectF::class.java)
            .also { it.isAccessible = true }

        @Suppress("UNCHECKED_CAST")
        val faces = (cells.get(view) as List<List<RectF>>).map { row ->
            row.map { RectF(face.invoke(view, it, RectF()) as RectF) }
        }
        return Drawn(faces, sizes, view.measuredHeight)
    }

    @Test
    fun everyKeyShrinksByTheSameAmountAndTheKeyboardStaysAsTall() {
        val usual = drawn()
        put(SettingKeys.AndroidKeySize.STORAGE, 80)
        val small = drawn()

        assertEquals(usual.height, small.height)
        val across = usual.faces.flatten().minOf { it.width() } * 0.2f
        usual.faces.flatten().zip(small.faces.flatten()).forEach { (before, after) ->
            assertEquals(across, before.width() - after.width(), SLACK)
            assertTrue(after.height() < before.height() * 0.85f)
            assertEquals(before.centerX(), after.centerX(), SLACK)
            assertEquals(before.centerY(), after.centerY(), SLACK)
        }
    }

    @Test
    fun theBiggestKeysStillLeaveAGapBetweenThem() {
        put(SettingKeys.AndroidKeySize.STORAGE, 110)
        for (layout in LAYOUTS) {
            val faces = drawn(layout).faces.flatten()
            for (one in faces) {
                for (other in faces) {
                    if (one === other) continue
                    val apart = maxOf(
                        other.left - one.right,
                        one.left - other.right,
                        other.top - one.bottom,
                        one.top - other.bottom
                    )
                    assertTrue("$layout $one $other", apart >= 1f - SLACK)
                }
            }
        }
    }

    @Test
    fun lettersAndTheOtherLabelsAreSizedApart() {
        val usual = drawn().sizes
        put(SettingKeys.AndroidKeyLetterSize.STORAGE, 80)
        val letters = drawn().sizes
        assertEquals(usual.getValue("a") * 0.8f, letters.getValue("a"), SLACK)
        assertEquals(usual.getValue("?123"), letters.getValue("?123"), SLACK)

        put(SettingKeys.AndroidKeyLetterSize.STORAGE, 100)
        put(SettingKeys.AndroidKeyLabelSize.STORAGE, 80)
        val labels = drawn().sizes
        assertEquals(usual.getValue("a"), labels.getValue("a"), SLACK)
        assertEquals(usual.getValue("?123") * 0.8f, labels.getValue("?123"), SLACK)
        assertEquals(usual.getValue("@") * 0.8f, labels.getValue("@"), SLACK)
    }

    @Test
    fun theLettersOnTheNineKeyFollowTheLetterSize() {
        val usual = drawn(KeyboardLayout.NINE_KEY).sizes
        put(SettingKeys.AndroidKeyLetterSize.STORAGE, 120)
        val bigger = drawn(KeyboardLayout.NINE_KEY).sizes
        assertEquals(usual.getValue("ABC") * 1.2f, bigger.getValue("ABC"), SLACK)
        assertEquals(usual.getValue("2"), bigger.getValue("2"), SLACK)
    }

    @Test
    fun theBiggestKeysStayInsideTheKeyboard() {
        for (margin in listOf(-2, 0, 3)) {
            put(SettingKeys.AndroidKeyVMargin.STORAGE, margin)
            put(SettingKeys.AndroidKeyHMargin.STORAGE, margin)
            for (layout in LAYOUTS) {
                put(SettingKeys.AndroidKeySize.STORAGE, 100)
                val usual = drawn(layout)
                put(SettingKeys.AndroidKeySize.STORAGE, 110)
                val big = drawn(layout)
                val faces = big.faces.flatten()
                assertTrue("$layout $margin", faces.minOf { it.top } >= -SLACK)
                assertTrue("$layout $margin", faces.minOf { it.left } >= -SLACK)
                assertTrue("$layout $margin", faces.maxOf { it.right } <= WIDTH + SLACK)
                val floor = usual.faces.flatten().maxOf { it.bottom } + maxOf(margin, 0)
                assertTrue("$layout $margin", faces.maxOf { it.bottom } <= floor + 0.1f)
                assertTrue(faces.first().height() > usual.faces.flatten().first().height())
            }
        }
    }

    @Test
    fun theColumnBesideTheNineKeysFollowsTheirFaces() {
        for (size in listOf(80, 100, 110)) {
            put(SettingKeys.AndroidKeySize.STORAGE, size)
            val view = KeyboardView(context)
            view.setLayout(KeyboardLayout.NINE_KEY)
            view.leadingFraction = 0.18f
            val drawn = drawn(view)
            val column = view.columnBounds(WIDTH, drawn.height)
            assertEquals("$size", drawn.faces[0][0].top, column.top.toFloat(), 1f)
            assertEquals("$size", drawn.faces[2][0].bottom, column.bottom.toFloat(), 1f)
        }
    }

    @Test
    fun theBiggestLettersStayInsideTheSmallestKeysAndKeepOneSize() {
        SettingsStore(context).setString(SettingKeys.AndroidLetterKeyCase.STORAGE, "upper")
        put(SettingKeys.AndroidKeySize.STORAGE, 80)
        put(SettingKeys.AndroidKeyLetterSize.STORAGE, 130)
        val drawn = drawn()
        val narrowest = drawn.faces.flatten().minOf { it.width() }
        assertTrue(drawn.sizes.getValue("W") * WIDE_GLYPH <= narrowest)
        assertEquals(1, ('A'..'Z').map { drawn.sizes.getValue(it.toString()) }.distinct().size)
    }

    @Test
    fun aLetterAndTheMarkUnderItBothFitTheKey() {
        for (size in listOf(80, 110)) {
            put(SettingKeys.AndroidKeySize.STORAGE, size)
            put(SettingKeys.AndroidKeyLetterSize.STORAGE, 130)
            put(SettingKeys.AndroidKeyLabelSize.STORAGE, 130)
            val drawn = drawn(KeyboardLayout.ZHUYIN)
            val stacked = drawn.sizes.getValue("ㄅ") + drawn.sizes.getValue("1")
            assertTrue("$size $stacked", stacked <= drawn.faces[0][0].height())
        }
    }
}

/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import app.msime.android.R
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val WIDTH = 2272

private fun context() = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }

private fun laidOut(layout: KeyboardLayout, width: Int): KeyboardView {
    val view = KeyboardView(context())
    view.setLayout(layout)
    view.measure(
        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
    )
    view.layout(0, 0, view.measuredWidth, view.measuredHeight)
    return view
}

private fun KeyboardView.cells(): List<List<RectF>> {
    val field = KeyboardView::class.java.getDeclaredField("keyRects").also { it.isAccessible = true }
    return (field.get(this) as List<*>).map { row -> (row as List<*>).map { it as RectF } }
}

private fun KeyboardView.dp(value: Float): Float = value * resources.displayMetrics.density

private fun KeyboardView.typedAt(x: Float, y: Float): KeyboardLayouts.Key? {
    var typed: KeyboardLayouts.Key? = null
    setListener(object : KeyboardView.Listener {
        override fun onKey(key: KeyboardLayouts.Key, action: Int) {
            typed = key
        }

        override fun onHeightChanged() = Unit
    })
    val now = SystemClock.uptimeMillis()
    for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
        val event = MotionEvent.obtain(now, now, action, x, y, 0)
        onTouchEvent(event)
        event.recycle()
    }
    return typed
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w866dp-h411dp-land-420dpi")
class LandscapeRowsTest {
    private fun assertRows(layout: KeyboardLayout, share: Float) {
        val view = laidOut(layout, WIDTH)
        val rows = view.cells()

        assertEquals((view.resources.displayMetrics.heightPixels * share).roundToInt(), view.measuredHeight)
        for ((above, below) in rows.zipWithNext()) {
            assertEquals(view.dp(4f), below[0].top - above[0].bottom, 0.5f)
        }
        val gaps = view.dp(4f) * (rows.size - 1)
        val each = (view.measuredHeight - view.dp(5f) - gaps) / rows.size
        for (row in rows) assertEquals(each, row[0].height(), 0.5f)
    }

    @Test
    fun theLetterRowsTakeTheHeightTheGapsGaveUp() = assertRows(KeyboardLayout.QWERTY, 0.45f)

    @Test
    fun theNineKeyRowsTakeTheHeightTheGapsGaveUp() = assertRows(KeyboardLayout.NINE_KEY, 0.45f)

    @Test
    fun theZhuyinRowsTakeTheHeightTheGapsGaveUp() = assertRows(KeyboardLayout.ZHUYIN, 0.55f)

    @Test
    fun noTouchBetweenTwoRowsIsLost() {
        val view = laidOut(KeyboardLayout.NINE_KEY, WIDTH)
        val rows = view.cells()
        val x = rows[0][0].centerX()

        var y = rows.first()[0].top
        while (y < rows.last()[0].bottom) {
            assertNotNull("nothing at $y", view.typedAt(x, y))
            y += 1f
        }
    }

    @Test
    fun aTouchInTheGapGoesToTheNearerRow() {
        val view = laidOut(KeyboardLayout.NINE_KEY, WIDTH)
        val rows = view.cells()
        val x = rows[0][0].centerX()
        val middle = (rows[0][0].bottom + rows[1][0].top) / 2f

        assertEquals("1", view.typedAt(x, middle - 1f)?.label)
        assertEquals("4", view.typedAt(x, middle + 1f)?.label)
    }

    @Test
    fun theLettersSitInTheMiddleOfATallKey() {
        val view = laidOut(KeyboardLayout.NINE_KEY, WIDTH)
        var baseline = 0f
        var centred = 0f
        view.draw(
            object : Canvas() {
                override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                    if (text != "ABC") return
                    baseline = y
                    centred = y + (paint.fontMetrics.ascent + paint.fontMetrics.descent) / 2f
                }
            }
        )

        assertTrue("$baseline", baseline > 0f)
        assertEquals(view.cells()[0][1].centerY(), centred, 0.5f)
    }

    private fun column(labels: Int, height: Int): ReadingColumn {
        val column = ReadingColumn(context())
        column.show(List(labels) { ReadingColumn.Item("$it", "$it") })
        column.measure(
            View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        column.layout(0, 0, column.measuredWidth, column.measuredHeight)
        return column
    }

    private fun ReadingColumn.item(index: Int): View = (getChildAt(0) as ViewGroup).getChildAt(index)

    @Test
    fun theFifthMarkOfTheColumnIsWhollyInView() {
        val column = column(5, 559)

        assertTrue("${column.item(4).bottom} of ${column.height}", column.item(4).bottom <= column.height)
    }

    @Test
    fun newMarksComeInAtTheHeightTheColumnAlreadyUses() {
        val column = column(5, 559)
        val fitted = column.item(0).height

        column.show(List(6) { ReadingColumn.Item("n$it", "n$it") })

        assertEquals(fitted, column.item(0).layoutParams.height)
    }

    @Test
    fun aLongerColumnIsFilledByWholeItems() {
        val column = column(8, 559)
        val height = column.item(0).height

        assertTrue("${column.height} by $height", column.height % height < 5)
        assertTrue(height <= (44f * column.resources.displayMetrics.density).roundToInt())
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class PortraitRowsAreLeftAloneTest {
    @Test
    fun theNineKeyColumnHoldsFourItemsWhenItIsAHairShortOfThem() {
        val column = ReadingColumn(context())
        column.show(List(6) { ReadingColumn.Item("$it", "$it") })
        column.measure(
            View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(458, View.MeasureSpec.EXACTLY)
        )
        column.layout(0, 0, column.measuredWidth, column.measuredHeight)

        assertEquals(114, (column.getChildAt(0) as ViewGroup).getChildAt(0).height)
    }

    @Test
    fun theGapsAndTheColumnItemsKeepTheirSizes() {
        val view = laidOut(KeyboardLayout.NINE_KEY, 1080)
        val rows = view.cells()
        assertEquals(view.dp(12f), rows[1][0].top - rows[0][0].bottom, 0.5f)

        val column = ReadingColumn(context())
        column.show(List(8) { ReadingColumn.Item("$it", "$it") })
        column.measure(
            View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(761, View.MeasureSpec.EXACTLY)
        )
        column.layout(0, 0, column.measuredWidth, column.measuredHeight)
        val item = (column.getChildAt(0) as ViewGroup).getChildAt(0).height
        assertTrue("$item", item >= view.dp(44f).roundToInt())
        assertTrue("$item", 761 % item < 6)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w640dp-h300dp-land-420dpi")
class ShortLandscapeKeyTest {
    @Test
    fun theLettersUnderANineKeyDigitStayInsideTheKey() {
        val view = laidOut(KeyboardLayout.NINE_KEY, 1680)
        var baseline = 0f
        view.draw(
            object : Canvas() {
                override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                    if (text == "ABC") baseline = y
                }
            }
        )
        val key = view.cells()[0][1]

        assertTrue("$baseline below ${key.bottom}", baseline > 0f && baseline <= key.bottom)
    }
}

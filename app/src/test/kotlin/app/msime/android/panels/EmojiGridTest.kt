/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import app.msime.android.core.PanelView
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val PHONE = 411
private const val PANEL = 313
private const val LEAST_CELL = 42
private val SHORT_KAOMOJI = "^".repeat(60)
private val LONG_KAOMOJI = "^".repeat(140)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
class EmojiGridTest {
    private val context: Context
        get() = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_Msime)

    private val tapped = ArrayList<Int>()

    private val listener = object : PanelView.Listener {
        override fun onItemTap(index: Int, text: String) {
            tapped.add(index)
        }

        override fun onItemLongPress(index: Int, text: String) = Unit

        override fun onClose() = Unit

        override fun onTabSelected(index: Int) = Unit

        override fun onBackspace() = Unit

        override fun onBackToKeyboard() = Unit
    }

    private val emoji = List(200) { "😀" }

    private fun panel(
        items: List<String> = emoji,
        width: Int = PHONE,
        height: Int = PANEL,
        tab: PanelTab = PanelTab.EMOJI
    ) = UnifiedPanelView(context) {}.also {
        it.picker.setListener(listener)
        it.select(tab)
        it.showGrid(listOf("表情", "人物"), 0, items)
        it.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        it.layout(0, 0, width, height)
    }

    private fun shown(view: View): Sequence<View> = sequence {
        if (view.visibility != View.VISIBLE) return@sequence
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(shown(view.getChildAt(i)))
    }

    private fun grid(root: UnifiedPanelView): View = shown(root.picker).first { it !is ViewGroup && it !is TextView }

    private fun touch(view: View, action: Int, x: Float, y: Float) {
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(now, now, action, x, y, 0)
        view.dispatchTouchEvent(event)
        event.recycle()
    }

    private fun draw(view: View) =
        view.draw(Canvas(Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)))

    private fun places(grid: View): Map<Int, Rect> {
        draw(grid)
        val found = sortedMapOf<Int, Rect>()
        for (y in 0 until grid.height) {
            for (x in 0 until grid.width) {
                tapped.clear()
                touch(grid, MotionEvent.ACTION_DOWN, x + 0.5f, y + 0.5f)
                touch(grid, MotionEvent.ACTION_UP, x + 0.5f, y + 0.5f)
                val index = tapped.singleOrNull() ?: continue
                found.getOrPut(index) { Rect(x, y, x + 1, y + 1) }.union(x, y, x + 1, y + 1)
            }
        }
        return found
    }

    private fun rows(places: Map<Int, Rect>) = places.values.groupBy { it.top }.toSortedMap().values.toList()

    private fun assertWholeRows(grid: View, rows: List<List<Rect>>) {
        val heights = rows.flatten().map { it.height() }
        assertTrue("$heights", heights.max() - heights.min() <= 1)
        assertTrue("${rows.last().first()} in ${grid.height}", rows.last().first().bottom <= grid.height)
        for (row in rows) {
            assertTrue("$row", row.zipWithNext().all { (left, right) -> left.right <= right.left })
            assertTrue("$row", row.last().right <= grid.width)
        }
    }

    @Test
    fun aPhoneScreenHoldsFourWholeRowsOfEight() {
        val grid = grid(panel())
        val rows = rows(places(grid))
        assertEquals(List(4) { 8 }, rows.map { it.size })
        assertWholeRows(grid, rows)
        assertTrue("$rows", rows.flatten().all { it.width() >= LEAST_CELL && it.height() >= 40 })
    }

    @Test
    fun aNarrowScreenTakesFewerColumnsSoNoCellIsUnderFortyTwoWide() {
        for ((width, columns) in listOf(360 to 8, 320 to 7)) {
            val grid = grid(panel(width = width))
            val rows = rows(places(grid))
            assertEquals("$width", columns, rows.first().size)
            assertTrue("$rows", rows.first().all { it.width() >= LEAST_CELL })
            assertWholeRows(grid, rows)
        }
    }

    @Test
    fun aLowerKeyboardShowsFewerRowsButNoHalfOne() {
        val grid = grid(panel(height = 260))
        val rows = rows(places(grid))
        assertEquals(3, rows.size)
        assertWholeRows(grid, rows)
    }

    @Test
    fun aTallerKeyboardShowsMoreRows() {
        val grid = grid(panel(height = 420))
        val rows = rows(places(grid))
        assertEquals(6, rows.size)
        assertWholeRows(grid, rows)
    }

    @Test
    fun aLargeFontLeavesTheGridAsItIs() {
        RuntimeEnvironment.setFontScale(1.3f)
        val grid = grid(panel())
        val rows = rows(places(grid))
        assertEquals(List(4) { 8 }, rows.map { it.size })
        assertWholeRows(grid, rows)
    }

    @Test
    fun shortSymbolsStandEightToARow() {
        val grid = grid(panel(items = List(100) { "，" }, tab = PanelTab.SYMBOL))
        assertEquals(List(4) { 8 }, rows(places(grid)).map { it.size })
    }

    @Test
    fun aKaomojiTakesTheWidthItNeeds() {
        val items = List(30) { if (it % 2 == 0) SHORT_KAOMOJI else LONG_KAOMOJI }
        val grid = grid(panel(items = items, tab = PanelTab.KAOMOJI))
        val places = places(grid)
        val short = places.getValue(0).width()
        val long = places.getValue(1).width()
        assertTrue("$short $long", short > LEAST_CELL && long > short)
        assertWholeRows(grid, rows(places))
    }

    @Test
    fun recentUseMixesBothInOneGrid() {
        val items = listOf("😀", LONG_KAOMOJI, "，", "👨‍👩‍👧‍👦")
        val places = places(grid(panel(items = items, tab = PanelTab.RECENT)))
        val cell = places.getValue(0).width()
        assertTrue("$places", abs(places.getValue(2).width() - cell) <= 1)
        assertTrue("$places", abs(places.getValue(3).width() - cell) <= 1)
        assertTrue("$places", places.getValue(1).width() >= 2 * cell - 1)
    }

    @Test
    fun aSwipeGoesOnWhereTheFirstPageStopped() {
        val root = panel()
        val grid = grid(root)
        draw(grid)
        touch(grid, MotionEvent.ACTION_DOWN, 300f, 20f)
        touch(grid, MotionEvent.ACTION_UP, 20f, 20f)
        draw(grid)
        tapped.clear()
        touch(grid, MotionEvent.ACTION_DOWN, 5f, 20f)
        touch(grid, MotionEvent.ACTION_UP, 5f, 20f)
        assertEquals(listOf(32), tapped)
    }

    @Test
    fun theTwoRowsOfNamesAreFortyHigh() {
        val root = panel()
        for (name in listOf("最近使用", "人物")) {
            val view = shown(root).filterIsInstance<TextView>().first { it.text.toString() == name }
            assertEquals(name, 40, view.height)
        }
    }
}

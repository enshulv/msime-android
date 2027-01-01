/*
 * SPDX-License-Identifier: GPL-3.0-only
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
private const val ROW = 44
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

    private fun assertApart(grid: View, rows: List<List<Rect>>) {
        for (row in rows) {
            assertTrue("$row", row.zipWithNext().all { (left, right) -> left.right <= right.left })
            assertTrue("$row", row.last().right <= grid.width)
            assertTrue("$row", row.all { it.width() >= LEAST_CELL && it.height() == ROW })
        }
    }

    private fun window(root: UnifiedPanelView) = grid(root).parent as View

    @Test
    fun everyItemStandsBelowTheOthersInRowsOfEight() {
        val grid = grid(panel(items = List(30) { "😀" }))
        val rows = rows(places(grid))
        assertEquals(listOf(8, 8, 8, 6), rows.map { it.size })
        assertEquals(4 * ROW, grid.height)
        assertApart(grid, rows)
    }

    @Test
    fun aNarrowScreenTakesFewerColumnsSoNoCellIsUnderFortyTwoWide() {
        for ((width, columns) in listOf(360 to 8, 320 to 7)) {
            val grid = grid(panel(items = List(20) { "😀" }, width = width))
            val rows = rows(places(grid))
            assertEquals("$width", columns, rows.first().size)
            assertApart(grid, rows)
        }
    }

    @Test
    fun aLowerKeyboardShowsLessOfTheSameGrid() {
        val low = panel(height = 260)
        val tall = panel(height = 420)
        assertEquals(grid(low).height, grid(tall).height)
        assertTrue(window(low).height < window(tall).height)
    }

    @Test
    fun aLargeFontLeavesTheGridAsItIs() {
        val before = grid(panel()).height
        RuntimeEnvironment.setFontScale(1.3f)
        assertEquals(before, grid(panel()).height)
    }

    @Test
    fun shortSymbolsStandEightToARow() {
        val grid = grid(panel(items = List(20) { "，" }, tab = PanelTab.SYMBOL))
        assertEquals(listOf(8, 8, 4), rows(places(grid)).map { it.size })
    }

    @Test
    fun aKaomojiTakesTheWidthItNeeds() {
        val items = List(30) { if (it % 2 == 0) SHORT_KAOMOJI else LONG_KAOMOJI }
        val grid = grid(panel(items = items, tab = PanelTab.KAOMOJI))
        val places = places(grid)
        val short = places.getValue(0).width()
        val long = places.getValue(1).width()
        assertTrue("$short $long", short > LEAST_CELL && long > short)
        assertApart(grid, rows(places))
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

    private fun drag(view: View, points: List<Pair<Float, Float>>) {
        val start = SystemClock.uptimeMillis()
        for ((step, point) in points.withIndex()) {
            val action = when (step) {
                0 -> MotionEvent.ACTION_DOWN
                points.lastIndex -> MotionEvent.ACTION_UP
                else -> MotionEvent.ACTION_MOVE
            }
            val event = MotionEvent.obtain(start, start + step * 300L, action, point.first, point.second, 0)
            view.dispatchTouchEvent(event)
            event.recycle()
        }
    }

    @Test
    fun draggingUpBringsTheNextRowsAndPicksNothing() {
        val root = panel()
        val window = window(root)
        drag(window, listOf(20f to 140f, 20f to 100f, 20f to 40f, 20f to 40f))
        assertTrue("${window.scrollY}", window.scrollY > ROW)
        assertEquals(emptyList<Int>(), tapped)

        val row = (window.scrollY + 20) / ROW
        drag(window, listOf(20f to 20f, 20f to 20f))
        assertEquals(listOf(row * 8), tapped)
    }

    @Test
    fun slidingOffAnItemSidewaysPicksNothing() {
        val window = window(panel())
        drag(window, listOf(20f to 20f, 200f to 20f, 200f to 20f))
        assertEquals(emptyList<Int>(), tapped)
        assertEquals(0, window.scrollY)
    }

    @Test
    fun anotherCategoryStartsAtTheTop() {
        val root = panel()
        val window = window(root)
        window.scrollTo(0, 300)
        root.showGrid(listOf("表情", "人物"), 1, emoji)
        assertEquals(0, window.scrollY)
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

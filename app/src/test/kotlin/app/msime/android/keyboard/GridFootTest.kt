/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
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

private const val UPRIGHT = 411
private const val ONE_HANDED = 340
private const val SIDEWAYS = 891

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
class GridFootTest {
    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }

    private class Board(val frame: ColumnFrame, val keys: KeyboardView, val column: ReadingColumn)

    private fun board(layout: KeyboardLayout, width: Int, shows: Boolean): Board {
        val frame = ColumnFrame(context)
        val keys = KeyboardView(context).apply { id = R.id.keyboard_view }
        val column = ReadingColumn(context).apply { id = R.id.reading_column }
        frame.addView(keys, android.view.ViewGroup.LayoutParams(-1, -2))
        frame.addView(column)
        keys.setLayout(layout)
        frame.showsColumn = shows
        frame.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        frame.layout(0, 0, width, frame.measuredHeight)
        return Board(frame, keys, column)
    }

    private fun faces(keys: KeyboardView): List<RectF> {
        val drawn = mutableListOf<RectF>()
        keys.draw(object : Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)) {
            override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) {
                drawn.add(RectF(rect))
            }

            override fun drawRoundRect(l: Float, t: Float, r: Float, b: Float, rx: Float, ry: Float, paint: Paint) {
                drawn.add(RectF(l, t, r, b))
            }
        })
        return drawn
    }

    private fun across(row: List<RectF>) = row.map { it.left to it.right }.distinct().sortedBy { it.first }

    private fun foot(keys: KeyboardView) = faces(keys).let { all ->
        val lowest = all.maxOf { it.bottom }
        across(all.filter { it.bottom > lowest - 3f })
    }

    private fun head(keys: KeyboardView) = faces(keys).let { all ->
        val highest = all.minOf { it.top }
        across(all.filter { it.top < highest + 3f })
    }

    private fun assertEdges(expected: List<Pair<Float, Float>>, actual: List<Pair<Float, Float>>) {
        assertEquals("$expected / $actual", expected.size, actual.size)
        expected.zip(actual).forEach { (above, below) ->
            assertEquals("$expected / $actual", above.first, below.first, 0.6f)
            assertEquals("$expected / $actual", above.second, below.second, 0.6f)
        }
    }

    private fun columns(board: Board) =
        listOf(board.column.left.toFloat() to board.column.right.toFloat()) + head(board.keys)

    private fun assertFootUnderTheColumnAndTheBlock(width: Int) {
        val board = board(KeyboardLayout.NUMBER_GRID, width, true)
        assertEdges(columns(board), foot(board.keys))
    }

    private fun assertKeypadFeet(width: Int) {
        for (layout in listOf(
            KeyboardLayout.FIELD_NUMBER,
            KeyboardLayout.FIELD_PHONE,
            KeyboardLayout.FIELD_DATETIME
        )) {
            val keys = board(layout, width, false).keys
            val above = head(keys)
            val below = foot(keys)
            val spanned = above.size - below.size
            assertEdges(
                above.dropLast(spanned + 1) + (above[above.size - spanned - 1].first to above.last().second),
                below
            )
        }
    }

    @Test
    fun theBottomRowStandsUnderTheColumnsAboveIt() {
        assertFootUnderTheColumnAndTheBlock(UPRIGHT)
        assertFootUnderTheColumnAndTheBlock(ONE_HANDED)
        assertKeypadFeet(UPRIGHT)
        assertKeypadFeet(ONE_HANDED)
    }

    @Test
    @Config(qualifiers = "zh-rCN-w891dp-h411dp-land-mdpi")
    fun theBottomRowStandsUnderTheColumnsAboveItSideways() {
        assertFootUnderTheColumnAndTheBlock(SIDEWAYS)
        assertKeypadFeet(SIDEWAYS)
    }

    @Test
    fun theNineKeyKeepsItsSymbolAndNumberKeysWhateverTheSettingSays() {
        val stored = SettingsStore(context).raw()
        for (choice in listOf("combined", "separate")) {
            stored.edit().putString(SettingKeys.AndroidSymbolNumberKeys.STORAGE, choice).commit()
            val view = KeyboardView(context).apply { setLayout(KeyboardLayout.NINE_KEY) }
            assertEquals(choice, listOf("符", "123"), view.shownRows.last().take(2).map { it.label })
        }
    }

    @Test
    fun theNineKeyKeepsSpaceTheWidestKey() {
        for (combined in listOf(false, true)) {
            val base = KeyboardLayouts.nineKey()
            val rows = if (combined) KeyboardLayouts.combined(base) else base
            val board = board(KeyboardLayout.NINE_KEY, UPRIGHT, true)
            val stand = KeyboardView(context)
            val keys = if (!combined) {
                board.keys
            } else {
                stand.standInForBottomRow(board.keys) { rows.last() }
                stand.measure(
                    View.MeasureSpec.makeMeasureSpec(UPRIGHT, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                )
                stand.layout(0, 0, UPRIGHT, stand.measuredHeight)
                stand
            }
            val widths = foot(keys).map { it.second - it.first }
            val space = rows.last().indexOfFirst { it.action == KeyAction.Space }
            widths.forEachIndexed { index, width ->
                if (index != space) assertTrue("$widths", widths[space] > width * 1.5f)
            }
        }
    }

    @Test
    fun aRowStandingInUnderAColumnAnswersUnderItToo() {
        val board = board(KeyboardLayout.NUMBER_GRID, UPRIGHT, true)
        val stand = KeyboardView(context)
        var tapped: KeyAction? = null
        stand.setListener(object : KeyboardView.Listener {
            override fun onKey(key: KeyboardLayouts.Key, action: Int) {
                tapped = key.action
            }

            override fun onHeightChanged() {}
        })
        stand.standInForBottomRow(board.keys) { it }
        stand.measure(
            View.MeasureSpec.makeMeasureSpec(UPRIGHT, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        stand.layout(0, 0, UPRIGHT, stand.measuredHeight)

        assertEdges(columns(board), foot(stand))
        val first = foot(stand).first()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val x = (first.first + first.second) / 2f
            val event = MotionEvent.obtain(0, 0, action, x, stand.height / 2f, 0)
            stand.dispatchTouchEvent(event)
            event.recycle()
        }
        assertEquals(KeyAction.Symbols, tapped)
    }
}

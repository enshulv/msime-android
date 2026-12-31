/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.RectF
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import app.msime.android.R
import app.msime.android.panels.HandwritingPanel
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import java.util.concurrent.TimeUnit
import kotlin.math.ceil
import kotlin.math.max
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val REST_MS = 500L
private const val STEP = 4

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class KeyHitAreaTest {
    @Before
    fun theFunctionRowHasSeparateSymbolAndNumberKeys() {
        SettingsStore(
            RuntimeEnvironment.getApplication()
        ).raw().edit().putString(SettingKeys.AndroidSymbolNumberKeys.STORAGE, "separate").commit()
    }

    private val layouts = mapOf(
        "qwerty" to KeyboardLayout.QWERTY,
        "semicolon" to KeyboardLayout.QWERTY_SEMICOLON,
        "romaji" to KeyboardLayout.ROMAJI,
        "jis" to KeyboardLayout.JIS,
        "nine" to KeyboardLayout.NINE_KEY,
        "zhuyin" to KeyboardLayout.ZHUYIN,
        "datetime" to KeyboardLayout.DATE_TIME,
        "numbers" to KeyboardLayout.NUMBERS,
        "number page" to KeyboardLayout.NUMBER_PAGE,
        "number field" to KeyboardLayout.FIELD_NUMBER,
        "phone field" to KeyboardLayout.FIELD_PHONE,
        "datetime field" to KeyboardLayout.FIELD_DATETIME,
        "fourteen" to KeyboardLayout.FOURTEEN_KEY,
        "eighteen" to KeyboardLayout.EIGHTEEN_KEY
    )

    private class Board(val view: KeyboardView, val typed: MutableList<KeyboardLayouts.Key>) {
        @Suppress("UNCHECKED_CAST")
        private fun <T> field(name: String): T =
            KeyboardView::class.java.getDeclaredField(name).also { it.isAccessible = true }.get(view) as T

        val rows: List<List<KeyboardLayouts.Key>> get() = field("rows")
        val cells: List<List<RectF>> get() = field("keyRects")

        fun faces(): List<RectF> {
            val face = KeyboardView::class.java.getDeclaredMethod(
                "appearanceRect",
                RectF::class.java,
                RectF::class.java
            )
                .also { it.isAccessible = true }
            return cells.flatten().map { RectF().also { out -> face.invoke(view, it, out) } }
        }

        fun tap(x: Float, y: Float): KeyboardLayouts.Key? {
            typed.clear()
            shadowOf(Looper.getMainLooper()).idleFor(REST_MS, TimeUnit.MILLISECONDS)
            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                val event = MotionEvent.obtain(0, 0, action, x, y, 0)
                view.onTouchEvent(event)
                event.recycle()
            }
            return typed.singleOrNull()
        }
    }

    private fun board(layout: KeyboardLayout, width: Int = 411, leading: Float = 0f): Board {
        val typed = mutableListOf<KeyboardLayouts.Key>()
        val view = KeyboardView(RuntimeEnvironment.getApplication())
        view.setLayout(layout)
        view.leadingFraction = leading
        view.setNewlineAllowed(true)
        view.setListener(object : KeyboardView.Listener {
            override fun onKey(key: KeyboardLayouts.Key, action: Int) {
                typed.add(key)
            }

            override fun onHeightChanged() = Unit
        })
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        return Board(view, typed)
    }

    private fun dead(board: Board, from: Int = 0): List<String> = (from until board.view.width step STEP).flatMap { x ->
        (0 until board.view.height step STEP).mapNotNull { y ->
            "$x,$y".takeIf { board.tap(x.toFloat(), y.toFloat()) == null }
        }
    }

    private fun everyPointHitsAKey(width: Int) {
        for ((name, layout) in layouts) {
            val board = board(layout, width)
            assertEquals(name, emptyList<String>(), dead(board).take(5))
            val last = board.view.width - 1f
            val bottom = board.view.height - 1f
            assertEquals(name, board.rows.last().last(), board.tap(last, bottom))
        }
    }

    @Test
    fun everyPointOfEveryKeyboardHitsAKey() = everyPointHitsAKey(411)

    @Test
    @Config(qualifiers = "zh-rCN-w891dp-h411dp-land-mdpi")
    fun everyPointOfEveryLandscapeKeyboardHitsAKey() = everyPointHitsAKey(891)

    @Test
    fun theKeyboardBesideTheReadingColumnHasNoDeadPointEither() {
        val board = board(KeyboardLayout.NINE_KEY, leading = 0.15f)
        assertEquals(emptyList<String>(), dead(board, from = 64).take(5))
        assertEquals(null, board.tap(10f, 100f))
        val bottomLeft = board.cells.last().first()
        assertEquals("符", board.tap(10f, bottomLeft.centerY())?.label)
    }

    private fun distance(cell: RectF, x: Float, y: Float): Float {
        val dx = max(max(cell.left - x, x - cell.right), 0f)
        val dy = max(max(cell.top - y, y - cell.bottom), 0f)
        return dx * dx + dy * dy
    }

    @Test
    fun aPointBetweenKeysGoesToTheNearestOne() {
        val board = board(KeyboardLayout.QWERTY)
        val (q, w) = board.cells[0]
        val between = (q.right + w.left) / 2
        assertEquals(board.rows[0][0], board.tap(between - 1f, q.centerY()))
        assertEquals(board.rows[0][1], board.tap(between + 1f, q.centerY()))
        val below = board.cells[1][0]
        assertEquals(board.rows[0][1], board.tap(w.centerX(), w.bottom + 1f))
        assertEquals(board.rows[1][0], board.tap(below.centerX(), below.top - 1f))
    }

    @Test
    fun theBlankEndsOfARowBelongToItsFirstAndLastKeys() {
        val board = board(KeyboardLayout.QWERTY)
        val row = board.cells[1]
        for (y in listOf(row[0].top + 1f, row[0].centerY(), row[0].bottom - 1f)) {
            assertEquals(board.rows[1].first(), board.tap(0f, y))
            assertEquals(board.rows[1].last(), board.tap(board.view.width - 1f, y))
        }
    }

    @Test
    fun noKeyIsNearerThanTheOneThatAnswersInsideTheKeys() {
        val board = board(KeyboardLayout.QWERTY)
        val faces = board.faces()
        val keys = board.rows.flatten()
        val middle = faces.subList(board.rows[0].size, board.rows[0].size + board.rows[1].size)
        val left = ceil(middle.first().left).toInt()
        val right = middle.last().right.toInt()
        for (x in left until right step STEP) {
            for (y in 0 until board.cells[2].first().bottom.toInt() step STEP) {
                val nearest = faces.minOf { distance(it, x.toFloat(), y.toFloat()) }
                val answered = keys.indexOf(board.tap(x.toFloat(), y.toFloat()))
                assertEquals("$x,$y", nearest, distance(faces[answered], x.toFloat(), y.toFloat()), 0.01f)
            }
        }
    }

    @Test
    fun theKeysBesideTheHandwritingCanvasLeaveNoGapBetweenThem() {
        val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }
        val panel = HandwritingPanel(context)
        panel.measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(260, View.MeasureSpec.EXACTLY)
        )
        panel.layout(0, 0, 411, 260)

        fun clickableAt(view: View, x: Int, y: Int): Boolean {
            if (x < 0 || y < 0 || x >= view.width || y >= view.height) return false
            if (view.hasOnClickListeners()) return true
            return view is ViewGroup && (0 until view.childCount).any {
                val child = view.getChildAt(it)
                clickableAt(child, x - child.left, y - child.top)
            }
        }

        val bottomRow = (208 until 260).flatMap { y -> (0 until 411).map { x -> x to y } }
        val sideColumn = (355 until 411).flatMap { x -> (0 until 208).map { y -> x to y } }
        val dead = (bottomRow + sideColumn).filterNot { (x, y) -> clickableAt(panel, x, y) }
        assertEquals(emptyList<Pair<Int, Int>>(), dead.take(5))
    }
}

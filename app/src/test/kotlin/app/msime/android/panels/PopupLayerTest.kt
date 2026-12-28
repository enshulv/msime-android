/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import android.app.Activity
import android.graphics.Rect
import android.graphics.RectF
import android.os.Looper
import android.os.SystemClock
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ScrollView
import android.widget.TextView
import app.msime.android.R
import app.msime.android.keyboard.KeyPopup
import app.msime.android.keyboard.KeyboardView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class PopupLayerTest {
    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }
    private val root = LayoutInflater.from(context).inflate(R.layout.ime_input, null) as FrameLayout
    private val overlay = root.findViewById<PopupLayer>(R.id.popup_overlay)
    private val anchor = root.findViewById<KeyboardView>(R.id.keyboard_view)
    private val popup = KeyPopup(overlay)

    private fun layout(): Int {
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2200, View.MeasureSpec.AT_MOST)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        return root.measuredHeight
    }

    private fun all(view: View): List<View> = listOf(view) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()

    private fun labels() = all(overlay).filterIsInstance<TextView>().map { it.text.toString() }

    private fun row(label: String) = all(overlay).filterIsInstance<TextView>().first { it.text.toString() == label }

    private fun items(picked: MutableList<String> = mutableListOf()) =
        listOf("表情", "符号", "剪贴板", "快捷短语").map { name -> KeyPopup.MenuItem(name) { picked.add(name) } }

    private fun chosenAt(key: RectF, items: Array<String>, x: Float, y: Float, ranked: Boolean = true): Int? {
        popup.showAltKeyboard(key, items, ranked)
        popup.onMove(x, y)
        return popup.commitAlt()?.toInt()
    }

    @Test
    fun theAlternatesAreRankedOutwardFromTheFinger() {
        layout()
        val items = Array(9) { "$it" }
        for (key in listOf(RectF(210f, 300f, 300f, 430f), RectF(760f, 300f, 850f, 430f))) {
            val nearest = HashMap<Int, Float>()
            for (x in 0 until 1080) {
                val item = chosenAt(key, items, x.toFloat(), key.centerY()) ?: continue
                val distance = kotlin.math.abs(x - key.centerX())
                nearest[item] = minOf(distance, nearest[item] ?: distance)
            }

            assertEquals(0, chosenAt(key, items, key.centerX(), key.centerY()))
            assertEquals(items.indices.toList(), nearest.keys.sortedBy { nearest.getValue(it) })
        }
    }

    @Test
    fun aRowOfMarksKeepsItsReadingOrder() {
        layout()
        val items = Array(9) { "$it" }
        val key = RectF(760f, 300f, 850f, 430f)
        val across = (0 until 1080).mapNotNull { chosenAt(key, items, it.toFloat(), key.centerY(), ranked = false) }
        val seen = across.distinct()

        assertEquals(0, chosenAt(key, items, key.centerX(), key.centerY(), ranked = false))
        assertEquals(1, seen.zipWithNext().count { (left, right) -> right != left - 1 })
    }

    @Test
    @Config(qualifiers = "zh-rCN-w360dp-h800dp-480dpi")
    fun alternatesThatDoNotFitOneRowSplitIntoTwoEvenOnes() {
        layout()
        val items = Array(12) { "$it" }
        val key = RectF(500f, 600f, 590f, 730f)
        val rows = (key.top.toInt() downTo 0 step 4).map { y ->
            (0 until 1080 step 4).mapNotNull { x -> chosenAt(key, items, x.toFloat(), y.toFloat()) }.toSortedSet()
        }.filter { it.isNotEmpty() }.distinct()

        assertEquals(listOf((0..5).toSet(), (6..11).toSet()), rows)
    }

    @Test
    fun theAlternateLetterBoxDoesNotStretchTheInputWindow() {
        val idle = layout()
        popup.showAltKeyboard(RectF(20f, 300f, 110f, 430f), arrayOf("A", "â", "ä"))
        assertEquals(idle, layout())
        assertEquals(idle, overlay.height)
    }

    @Test
    fun aMenuLivesInsideTheInputWindowWithoutStretchingIt() {
        val idle = layout()
        popup.showMenu(anchor, items())
        assertEquals(idle, layout())
        assertEquals(listOf("表情", "符号", "剪贴板", "快捷短语"), labels())
        val last = row("快捷短语")
        val box = Rect(0, 0, last.width, last.height)
        overlay.offsetDescendantRectToMyCoords(last, box)
        assertTrue("menu row $box leaves the window of height $idle", box.top >= 0 && box.bottom <= idle)
    }

    @Test
    fun choosingARowRunsItAndClosesTheMenu() {
        layout()
        val picked = mutableListOf<String>()
        popup.showMenu(anchor, items(picked))
        layout()
        row("符号").performClick()
        assertEquals(listOf("符号"), picked)
        assertEquals(emptyList<String>(), labels())
    }

    @Test
    fun touchingOutsideTheMenuOnlyClosesIt() {
        Robolectric.buildActivity(Activity::class.java).setup().get().setContentView(root)
        shadowOf(Looper.getMainLooper()).idle()
        val height = layout()
        val picked = mutableListOf<String>()
        popup.showMenu(anchor, items(picked))
        layout()
        assertEquals(4, labels().size)
        val now = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(now, now, action, 1070f, height - 5f, 0)
            root.dispatchTouchEvent(event)
            event.recycle()
        }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(emptyList<String>(), labels())
        assertEquals(emptyList<String>(), picked)
    }

    @Test
    fun aMenuTallerThanTheWindowScrollsInsideIt() {
        val idle = layout()
        popup.showMenu(anchor, (1..20).map { KeyPopup.MenuItem("项$it") {} })
        assertEquals(idle, layout())
        val scroll = all(overlay).filterIsInstance<ScrollView>().single()
        assertTrue(scroll.height in 1..idle)
        assertTrue(scroll.getChildAt(0).height > scroll.height)
    }
}

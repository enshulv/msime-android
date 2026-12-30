/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import android.app.Activity
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import app.msime.android.keyboard.OneHanded
import app.msime.android.settings.SettingKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private val rules =
    ToolbarRules(listOf("settings", "trad", "clipboard", "emoji"), SettingKeys.AndroidToolbarItems.MAX_ITEMS)

private fun context() = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }

private fun View.place(width: Int, height: Int) {
    measure(
        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
    )
    layout(0, 0, width, height)
}

private fun View.touch(action: Int, x: Float, y: Float) {
    val event = MotionEvent.obtain(0, 0, action, x, y, 0)
    dispatchTouchEvent(event)
    event.recycle()
}

private fun View.tapAt(x: Float, y: Float) {
    touch(MotionEvent.ACTION_DOWN, x, y)
    touch(MotionEvent.ACTION_UP, x, y)
    shadowOf(Looper.getMainLooper()).idle()
}

private fun View.descendants(): List<View> {
    val group = this as? ViewGroup ?: return listOf(this)
    return listOf(this) + (0 until group.childCount).flatMap { group.getChildAt(it).descendants() }
}

private fun View.described(description: String) = descendants().first { it.contentDescription == description }

private fun View.labelled(text: String) = descendants().first { it is TextView && it.text.toString() == text }

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class ToolbarViewTest {
    private val taps = mutableListOf<String>()
    private val screen = Robolectric.buildActivity(Activity::class.java).also { context() }.setup().get()
    private val bar = ToolbarView(screen.apply { setTheme(R.style.Theme_Msime) }).apply {
        listener = object : ToolbarView.Listener {
            override fun onMenu() {
                taps.add("menu")
            }

            override fun onTool(tool: ToolbarTool) {
                taps.add(tool.id)
            }

            override fun onEdit() {
                taps.add("edit")
            }
        }
        show(ToolbarOrder.of(rules.factory, rules).tools, 0xFF000000.toInt(), ToolStates())
        screen.setContentView(this)
        place(411, 52)
    }

    @Test
    fun theWholeCellIsTappable() {
        bar.tapAt(1f, 1f)
        bar.tapAt(70f, 51f)
        bar.tapAt(200f, 1f)
        bar.tapAt(405f, 1f)
        assertEquals(listOf("emoji", "settings", "clipboard", "menu"), taps)
    }

    @Test
    fun theEmojiButtonIsFixedAndTheMoreButtonClosesTheRow() {
        bar.show(listOf(ToolbarTool.HIDE), 0xFF000000.toInt(), ToolStates())
        assertEquals(3, bar.childCount)
        assertEquals("表情", bar.getChildAt(0).contentDescription)
        assertEquals("功能菜单", bar.getChildAt(2).contentDescription)
    }

    @Test
    fun longPressingAnyButtonAsksToEdit() {
        bar.getChildAt(0).performLongClick()
        bar.getChildAt(3).performLongClick()
        assertEquals(listOf("edit", "edit"), taps)
    }

    @Test
    fun anActiveToolIsMarked() {
        bar.show(listOf(ToolbarTool.ONE_HANDED), 0xFF000000.toInt(), ToolStates(oneHanded = OneHanded.RIGHT))
        assertTrue(bar.getChildAt(1).isSelected)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class ToolbarEditorViewTest {
    private val saved = mutableListOf<List<String>>()
    private var full = 0
    private var done = 0

    private val editor = ToolbarEditorView(context()).apply {
        listener = object : ToolbarEditorView.Listener {
            override fun onChanged(ids: List<String>) {
                saved.add(ids)
            }

            override fun onFull() {
                full++
            }

            override fun onDone() {
                done++
            }
        }
        show(ToolbarOrder.of(rules.factory, rules))
        place(411, 352)
    }

    private val preview get() = editor.getChildAt(0)

    private fun drag(fromX: Float, toX: Float, toY: Float = 30f) {
        preview.touch(MotionEvent.ACTION_DOWN, fromX, 30f)
        preview.touch(MotionEvent.ACTION_MOVE, toX, toY)
        preview.touch(MotionEvent.ACTION_UP, toX, toY)
        editor.place(411, 352)
    }

    @Test
    fun draggingEmojiBeforeSettingsSavesTheNewOrder() {
        drag(255f, 81f)
        assertEquals(listOf(listOf("emoji", "settings", "trad", "clipboard")), saved)
    }

    @Test
    fun droppingOutsideTheRowLandsOnTheNearestEnd() {
        drag(81f, -40f, 300f)
        assertEquals(listOf(listOf("settings", "trad", "clipboard", "emoji")), saved.ifEmpty { listOf(rules.factory) })
        drag(81f, 900f, 300f)
        assertEquals(listOf("trad", "clipboard", "emoji", "settings"), saved.last())
    }

    @Test
    fun aCancelledDragKeepsTheOrder() {
        preview.touch(MotionEvent.ACTION_DOWN, 255f, 30f)
        preview.touch(MotionEvent.ACTION_MOVE, 81f, 30f)
        preview.touch(MotionEvent.ACTION_CANCEL, 81f, 30f)
        assertEquals(emptyList<List<String>>(), saved)
    }

    @Test
    fun theMenuButtonCannotBeDragged() {
        drag(23f, 300f)
        assertEquals(emptyList<List<String>>(), saved)
    }

    @Test
    fun tappingTheMinusBadgeRemovesThatTool() {
        preview.tapAt(139f + 14f, 12f)
        assertEquals(listOf(listOf("settings", "clipboard", "emoji")), saved)
    }

    @Test
    fun tappingTheIconBodyRemovesNothing() {
        preview.tapAt(139f, 30f)
        assertEquals(emptyList<List<String>>(), saved)
    }

    @Test
    fun theGridAddsRemovesAndRefusesWhenFull() {
        editor.described("单手模式").performClick()
        editor.described("收起键盘").performClick()
        editor.described("符号").performClick()
        assertEquals(rules.factory + listOf("one_handed", "hide"), saved.last())
        assertEquals(1, full)
        editor.described("收起键盘").performClick()
        assertEquals(rules.factory + "one_handed", saved.last())
    }

    @Test
    fun eachToolOnTheBarHasItsOwnRoundedBlock() {
        val block = editor.described("设置").background
        assertTrue(block is android.graphics.drawable.InsetDrawable)
        assertTrue(editor.described("符号").background == null)
    }

    @Test
    fun aLongPressOnTheFlagAlsoOpensTheEditor() {
        var edits = 0
        val toolbar = ToolbarView(context())
        toolbar.listener = object : ToolbarView.Listener {
            override fun onMenu() = Unit

            override fun onTool(tool: ToolbarTool) = Unit

            override fun onEdit() {
                edits++
            }
        }
        val flag = android.widget.ImageButton(context())

        toolbar.flag(flag)

        assertTrue(flag.performLongClick())
        assertEquals(1, edits)
    }

    @Test
    fun restoreAndDone() {
        editor.described("剪贴板").performClick()
        editor.labelled("恢复默认").performClick()
        editor.labelled("完成").performClick()
        assertEquals(rules.factory, saved.last())
        assertEquals(1, done)
    }

    @Test
    fun screenReadersCanMoveAndRemove() {
        fun act(tool: String, label: String) {
            val cell = preview.described("工具栏上的$tool")
            val info = cell.createAccessibilityNodeInfo()
            val action = info.actionList.first { it.label == label }
            cell.performAccessibilityAction(action.id, null)
            editor.place(411, 352)
        }
        act("表情", "左移")
        assertEquals(listOf("settings", "trad", "emoji", "clipboard"), saved.last())
        act("设置", "右移")
        assertEquals(listOf("trad", "settings", "emoji", "clipboard"), saved.last())
        act("表情", "移除")
        assertEquals(listOf("trad", "settings", "clipboard"), saved.last())
    }
}

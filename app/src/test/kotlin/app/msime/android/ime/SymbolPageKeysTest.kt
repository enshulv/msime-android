/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.data.RecentItems
import app.msime.android.engine.PanelFind
import app.msime.android.keyboard.KeyboardLayout
import app.msime.android.keyboard.KeyboardView
import app.msime.android.panels.KeyboardPanel
import app.msime.android.panels.PanelTab
import app.msime.android.privacy.RecordPermit
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
class SymbolPageKeysTest {
    private val activity = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
    private val calls = mutableListOf<String>()

    init {
        SettingsStore(activity).raw().edit().putString(SettingKeys.AndroidSymbolNumberKeys.STORAGE, "separate").apply()
    }

    private val letters = KeyboardView(activity).apply {
        setLayout(KeyboardLayout.QWERTY)
        size(this, 241)
    }

    private val environment = object : UnifiedPanelController.Environment {
        override val context = activity
        override val keys: KeyboardView = letters
        override fun copy(text: String) {}
        override fun notify(text: String) {}
    }

    private val actions = object : KeyboardPanel.Actions {
        override fun refresh() {}
        override fun commit(text: String) {
            calls.add("commit $text")
        }
        override fun punctuate(ascii: Char) {
            calls.add("punctuate $ascii")
        }
        override fun close() {
            calls.add("close")
        }
        override fun returnToLetters() {
            calls.add("letters")
        }
        override fun delete() {
            calls.add("delete")
        }
        override fun space() {
            calls.add("space")
        }
        override fun enter() {
            calls.add("enter")
        }
        override fun paste(text: String) {}
    }

    private val tables = object : PickerTables {
        override fun emojiCategories() = listOf("表情")
        override fun emoji(category: Int) = listOf("😀")
        override fun kaomoji() = emptyList<String>()
        override fun symbolGroups() = listOf("数学")
        override fun symbols(group: Int) = listOf("＋")
    }

    private val searching = object : PanelSearch.Environment {
        override val context = activity
        override fun find(tab: PanelTab, typed: String) = emptyList<PanelFind>()
        override fun open(panel: KeyboardPanel) {
            calls.add("search")
        }
        override fun back(tab: PanelTab, locked: Boolean) {}
    }

    private val controller = UnifiedPanelController(
        environment,
        PanelContents(tables, RecentItems(activity), common = CommonSymbols("常用", { true })) { true },
        RecentItems(activity),
        PanelSearch(searching, PanelContents(tables, RecentItems(activity)) { true }) { _, _ -> }
    ) { null as RecordPermit? }

    private fun size(view: View, height: Int) {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
    }

    private fun open(tab: PanelTab) {
        controller.show(tab)
        controller.opened(actions)
        size(controller.view, 283)
    }

    private fun row(root: View = controller.view): KeyboardView? = when {
        root.visibility != View.VISIBLE -> null
        root is KeyboardView -> root
        root is ViewGroup -> (0 until root.childCount).firstNotNullOfOrNull { row(root.getChildAt(it)) }
        else -> null
    }

    private fun lowestFaces(view: KeyboardView): List<RectF> {
        val drawn = mutableListOf<RectF>()
        view.draw(object : Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)) {
            override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) {
                drawn.add(RectF(rect))
            }

            override fun drawRoundRect(l: Float, t: Float, r: Float, b: Float, rx: Float, ry: Float, paint: Paint) {
                drawn.add(RectF(l, t, r, b))
            }
        })
        val lowest = drawn.maxOf { it.bottom }
        return drawn.filter { it.bottom > lowest - 1f }
    }

    private fun tap(view: KeyboardView, index: Int) {
        val face = lowestFaces(view)[index]
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(0, 0, action, face.centerX(), face.centerY() - 2f, 0)
            view.dispatchTouchEvent(event)
            event.recycle()
        }
    }

    private fun across(faces: List<RectF>) = faces.map { it.left to it.right }

    private fun heights(faces: List<RectF>) = faces.map { it.height() }

    @Test
    fun theSymbolPageEndsWithTheSameRowOfKeysAsTheLetters() {
        open(PanelTab.SYMBOL)

        val under = lowestFaces(row()!!)
        val typed = lowestFaces(letters)
        assertEquals(across(typed), across(under))
        assertEquals(heights(typed), heights(under))
        val keys = row()!!
        val above = generateSequence(keys as View) { it.parent as? View }.takeWhile { it !== controller.view }
        val top = above.sumOf { it.top } + under.first().top
        assertEquals(controller.view.height - letters.height + typed.first().top, top, 1f)
    }

    @Test
    fun theKeysOfThatRowDoWhatTheySay() {
        open(PanelTab.SYMBOL)
        val keys = row()!!

        for (index in listOf(0, 3, 4, 5, 6)) tap(keys, index)

        assertEquals(
            listOf("close", "space", "punctuate .", "letters", "delete", "enter"),
            calls
        )
    }

    @Test
    fun backIsLetteredAtTheSameSizeAsLock() {
        open(PanelTab.SYMBOL)
        val sizes = mutableMapOf<String, Float>()

        row()!!.draw(object : Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)) {
            override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                sizes[text] = paint.textSize
            }
        })

        assertEquals(sizes.getValue("锁定"), sizes.getValue("返回"), 0f)
    }

    @Test
    fun aLockedSymbolPageStaysAfterAMark() {
        open(PanelTab.SYMBOL)
        tap(row()!!, 1)

        tap(row()!!, 4)

        assertEquals(listOf("punctuate ."), calls)
    }

    @Test
    fun theCommaOfThatRowGivesWayToSearch() {
        open(PanelTab.SYMBOL)
        tap(row()!!, 2)

        assertEquals(listOf("search"), calls)
    }

    @Test
    fun everyKeyboardWithASymbolKeyLeadsToTheSameRow() {
        for (layout in listOf(KeyboardLayout.NUMBER_PAGE, KeyboardLayout.NUMBER_GRID)) {
            letters.setLayout(layout)
            size(letters, 241)
            calls.clear()
            open(PanelTab.SYMBOL)
            val faces = texts(controller.view)

            for (key in listOf("ABC", "锁定", "搜索", "删除")) assertTrue("$layout $key $faces", key in faces)
        }
    }

    private fun texts(root: View): List<String> = when {
        root.visibility != View.VISIBLE -> emptyList()
        root is TextView -> listOf(root.text.toString())
        root is ViewGroup -> (0 until root.childCount).flatMap { texts(root.getChildAt(it)) }
        else -> emptyList()
    }

    @Test
    fun theOtherTabsKeepTheirOwnKeys() {
        open(PanelTab.EMOJI)

        assertEquals(null, row())
    }
}

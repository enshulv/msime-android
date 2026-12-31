/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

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

private val SPELLING_PINYIN = KeySpelling(composing = true, chinese = true, separates = true)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class NineKeyFaceTest {
    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }
    private val typed = mutableListOf<KeyAction>()
    private val separateKeys = SettingsStore(RuntimeEnvironment.getApplication()).raw()
        .edit().putString(SettingKeys.AndroidSymbolNumberKeys.STORAGE, "separate").commit()
    private val view = KeyboardView(context).also {
        it.setLayout(KeyboardLayout.NINE_KEY)
        it.setListener(object : KeyboardView.Listener {
            override fun onKey(key: KeyboardLayouts.Key, action: Int) {
                typed.add(key.action)
            }

            override fun onHeightChanged() = Unit
        })
        it.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        it.layout(0, 0, it.measuredWidth, it.measuredHeight)
    }

    private fun drawn(): List<String> {
        val texts = mutableListOf<String>()
        view.draw(
            object : Canvas() {
                override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                    texts.add(text)
                }
            }
        )
        return texts
    }

    private fun tap(row: Int, column: Int) {
        val field = KeyboardView::class.java.getDeclaredField("keyRects").also { it.isAccessible = true }
        val cell = ((field.get(view) as List<*>)[row] as List<*>)[column] as RectF
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(0, 0, action, cell.centerX(), cell.centerY(), 0)
            view.onTouchEvent(event)
            event.recycle()
        }
    }

    @Test
    fun theSecondSideKeySaysClearWheneverSomethingIsBeingSpelled() {
        view.setSpelling(KeySpelling(composing = true))
        assertTrue("重输" in drawn())
        view.setNewlineAllowed(true)
        assertTrue("重输" in drawn())
    }

    @Test
    fun theLettersAreTheFaceAndTheDigitSitsInTheCorner() {
        val texts = drawn()
        assertTrue(texts.toString(), texts.containsAll(listOf("ABC", "2", "WXYZ", "9", "0", "符", "123")))
    }

    @Test
    fun theOneKeyAndTheSecondSideKeyReadByState() {
        assertTrue(drawn().containsAll(listOf("表情", "，。?!")))
        view.setNewlineAllowed(true)
        assertTrue("换行" in drawn())
        view.setSpelling(SPELLING_PINYIN)
        val composing = drawn()
        assertTrue(composing.toString(), composing.containsAll(listOf("重输", "分词")))
    }

    @Test
    fun theSecondSideKeyAnswersInEveryState() {
        tap(1, 3)
        view.setNewlineAllowed(true)
        tap(1, 3)
        view.setNewlineAllowed(false)
        view.setSpelling(SPELLING_PINYIN)
        tap(1, 3)
        assertEquals(listOf<KeyAction>(KeyAction.Retype, KeyAction.Retype, KeyAction.Retype), typed)
    }

    @Test
    fun theShiftKeyNamesWhatItDoesWhileSpelling() {
        view.setLayout(KeyboardLayout.QWERTY)
        view.setSpelling(SPELLING_PINYIN)
        assertTrue("分词" in drawn())
    }
}

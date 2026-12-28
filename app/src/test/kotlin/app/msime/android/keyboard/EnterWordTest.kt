/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import app.msime.android.R
import app.msime.android.ime.EditorTraits
import app.msime.android.theme.ThemeManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w390dp-h848dp-mdpi")
class EnterWordTest {
    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }

    private class Drawn(val words: List<String>, val faces: List<Int>)

    private fun drawn(word: Int?): Drawn {
        val view = KeyboardView(context)
        view.setLayout(KeyboardLayout.QWERTY)
        view.setEnterIcon("enter", word)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(390, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val words = ArrayList<String>()
        val faces = ArrayList<Int>()
        view.draw(object : Canvas(Bitmap.createBitmap(390, view.measuredHeight, Bitmap.Config.ARGB_8888)) {
            override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                words.add(text)
            }

            override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) {
                faces.add(paint.color)
            }
        })
        return Drawn(words, faces)
    }

    private fun wordFor(options: Int) = EditorTraits.enterWord(
        EditorInfo().also {
            it.inputType = InputType.TYPE_CLASS_TEXT
            it.imeOptions = options
        }
    )

    @Test
    fun eachDeclaredActionHasItsWordAndAPlainLineBreakHasNone() {
        assertEquals(
            listOf("搜索", "发送", "前往", "完成", "下一项"),
            listOf(
                EditorInfo.IME_ACTION_SEARCH,
                EditorInfo.IME_ACTION_SEND,
                EditorInfo.IME_ACTION_GO,
                EditorInfo.IME_ACTION_DONE,
                EditorInfo.IME_ACTION_NEXT
            ).map { context.getString(wordFor(it)!!) }
        )
        assertNull(wordFor(EditorInfo.IME_ACTION_UNSPECIFIED))
        assertNull(wordFor(EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_ENTER_ACTION))
    }

    @Test
    fun anActionWritesItsWordOnASolidAccentKey() {
        val accent = ThemeManager.keyboardPalette(context).activeBackground

        val plain = drawn(null)
        val search = drawn(R.string.key_spoken_search)

        assertTrue("q" in plain.words)
        assertFalse("搜索" in plain.words)
        assertFalse(accent in plain.faces)
        assertTrue("搜索" in search.words)
        assertTrue(accent in search.faces)
    }
}

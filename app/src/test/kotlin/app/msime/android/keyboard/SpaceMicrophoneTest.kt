/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.view.View
import app.msime.android.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val INK_MIDDLE = -5f
private const val GLYPH_MIDDLE = 11.5f / 24f

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi", shadows = [InkInTheLowerLeft::class])
class SpaceMicrophoneTest {
    private val view = KeyboardView(RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) })

    private var baseline = 0f

    private fun nameAt(layout: KeyboardLayout = KeyboardLayout.QWERTY, width: Int = 411): Float? {
        view.setLayout(layout)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        var found: Float? = null
        view.draw(
            object : Canvas() {
                override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                    if (text == "拼音") {
                        found = x
                        baseline = y
                    }
                }
            }
        )
        return found
    }

    @Test
    fun theNameMakesRoomForTheMicrophoneSoThatTheTwoStandCentredTogether() {
        val alone = nameAt()!!
        view.talksOnSpace = true

        assertEquals(alone + 9.5f, nameAt()!!, 0.01f)
    }

    private fun microphoneDrawn(): () -> Rect? {
        var drawn: Rect? = null
        KeyboardView::class.java.getDeclaredField("iconMic").also { it.isAccessible = true }.set(
            view,
            object : ColorDrawable() {
                override fun draw(canvas: Canvas) {
                    drawn = copyBounds()
                }
            }
        )
        return { drawn.also { drawn = null } }
    }

    @Test
    fun theMicrophoneIsDrawnLeftOfTheNameOnlyWhileVoiceIsOffered() {
        val drawn = microphoneDrawn()
        nameAt()
        assertNull(drawn())

        view.talksOnSpace = true
        val name = nameAt()!!
        val microphone = drawn()!!
        assertEquals(15 to 15, microphone.width() to microphone.height())
        assertTrue("$microphone $name", microphone.right < name)
    }

    @Test
    fun theMicrophoneAndTheNameShareTheMiddleOfTheKey() {
        val drawn = microphoneDrawn()
        view.talksOnSpace = true
        nameAt()
        val microphone = drawn()!!
        val middleOfTheName = baseline + INK_MIDDLE

        assertEquals(middleOfTheName, microphone.top + microphone.height() * GLYPH_MIDDLE, 0.51f)
        view.talksOnSpace = false
        nameAt()
        assertEquals(middleOfTheName, baseline + INK_MIDDLE, 0.01f)
        assertEquals(spaceMiddle(), middleOfTheName, 0.01f)
    }

    @Suppress("UNCHECKED_CAST")
    private fun spaceMiddle(): Float {
        fun <T> field(name: String) =
            KeyboardView::class.java.getDeclaredField(name).also { it.isAccessible = true }.get(view) as T
        val key = field<List<List<KeyboardLayouts.Key>>>("rows").flatten().single { it.action == KeyAction.Space }
        val find = KeyboardView::class.java.getDeclaredMethod("findRect", KeyboardLayouts.Key::class.java)
        return (find.also { it.isAccessible = true }.invoke(view, key) as RectF).centerY()
    }

    @Test
    fun aSpaceBarTooNarrowForBothKeepsOnlyTheName() {
        val drawn = microphoneDrawn()
        view.talksOnSpace = true

        val name = nameAt(width = 70)
        assertNull(drawn())
        view.talksOnSpace = false
        assertEquals(nameAt(width = 70), name)
    }

    @Test
    fun theNumberPadsStayBlank() {
        view.talksOnSpace = true

        assertEquals(null, nameAt(KeyboardLayout.NUMBER_GRID))
    }

    @Test
    fun aRowStandingInForTheKeyboardOffersNoVoiceBecauseItCannotRecord() {
        view.talksOnSpace = true
        nameAt()
        val row = KeyboardView(view.context)

        assertTrue(row.standInForBottomRow(view) { it })
        assertFalse(row.talksOnSpace)
    }
}

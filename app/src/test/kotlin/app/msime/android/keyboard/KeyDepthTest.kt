/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import androidx.core.graphics.ColorUtils
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.skin.BuiltInTheme
import app.msime.android.skin.Look
import app.msime.android.skin.SkinChoice
import app.msime.android.skin.SkinDesign
import app.msime.android.skin.SkinLibrary
import app.msime.android.theme.ThemeManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class KeyDepthTest {
    @Before
    fun theFunctionRowHasSeparateSymbolAndNumberKeys() {
        SettingsStore(
            RuntimeEnvironment.getApplication()
        ).raw().edit().putString(SettingKeys.AndroidSymbolNumberKeys.STORAGE, "separate").commit()
    }

    private val context get() = RuntimeEnvironment.getApplication()

    private class Drawn(val colour: Int, val rect: RectF, val radius: Float)

    private fun keyboard(layout: KeyboardLayout = KeyboardLayout.QWERTY) = KeyboardView(context).apply {
        setLayout(layout)
        measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        layout(0, 0, measuredWidth, measuredHeight)
    }

    private fun drawn(view: KeyboardView): List<Drawn> {
        val calls = mutableListOf<Drawn>()
        view.draw(object : Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)) {
            override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) {
                calls.add(Drawn(paint.color, RectF(rect), rx))
            }

            override fun drawRoundRect(l: Float, t: Float, r: Float, b: Float, rx: Float, ry: Float, paint: Paint) {
                calls.add(Drawn(paint.color, RectF(l, t, r, b), rx))
            }
        })
        return calls
    }

    private val keys = KeyboardLayout.QWERTY.rows().flatten()

    private fun faces(calls: List<Drawn>) = calls.chunked(2).map { it.last() }

    private fun face(calls: List<Drawn>, label: String) = faces(calls)[keys.indexOfFirst { it.label == label }]

    private fun behind(): Int {
        val palette = ThemeManager.keyboardPalette(context)
        val window = ColorUtils.compositeColors(palette.backgroundColor, Color.BLACK)
        return ColorUtils.compositeColors(palette.keyboardColor, window)
    }

    private fun contrast(colour: Int) =
        ColorUtils.calculateContrast(ColorUtils.compositeColors(colour, behind()), behind())

    private val looks = listOf(ThemeManager.KB_THEME_AUTO) + BuiltInTheme.entries.map { it.id }

    @Test
    fun aFreshInstallDrawsEveryKeyWithAThinLineUnderItAndSixDpCorners() {
        val calls = drawn(keyboard())

        assertEquals(keys.size * 2, calls.size)
        for ((under, face) in calls.chunked(2).map { it.first() to it.last() }) {
            assertEquals(face.rect.left, under.rect.left, 0f)
            assertEquals(face.rect.right, under.rect.right, 0f)
            assertEquals(1.7f, under.rect.bottom - face.rect.bottom, 0.01f)
            assertEquals(1.7f, under.rect.top - face.rect.top, 0.01f)
            assertEquals(6f, face.radius, 0f)
        }
    }

    @Test
    fun whatWasSavedForBordersAndCornersStays() {
        SettingsStore(context).setBool(SettingKeys.AndroidKeyBorder.STORAGE, false)
        SettingsStore(context).raw().edit().putInt(SettingKeys.AndroidKeyRadius.STORAGE, 4).commit()

        val calls = drawn(keyboard())

        assertEquals(keys.size, calls.size)
        assertEquals(setOf(4f), calls.map { it.radius }.toSet())
    }

    @Test
    fun facesReachTwoDpFurtherDownWithoutGrowingTheKeyboard() {
        val view = keyboard()
        val letters = faces(drawn(view))

        assertEquals(241, view.height)
        assertEquals(0f, letters.first().rect.top, 0f)
        assertEquals(52f, letters.first().rect.height(), 0.01f)
        assertTrue(letters.last().rect.bottom + 1.7f <= view.height)
    }

    @Test
    @Config(qualifiers = "+land")
    fun aSidewaysKeyboardHasNoRoomToGiveItsFaces() {
        val view = keyboard()
        val first = faces(drawn(view)).first()
        val cell = (view.height - 5f - 3 * 4f) / 4

        assertEquals(cell, first.rect.height(), 0.01f)
    }

    @Test
    fun aTapBetweenTwoRowsLandsOnTheSameKeyAsBefore() {
        val view = keyboard()
        val typed = mutableListOf<String>()
        view.setListener(object : KeyboardView.Listener {
            override fun onKey(key: KeyboardLayouts.Key, action: Int) {
                typed.add(key.label)
            }

            override fun onHeightChanged() {}
        })
        val top = face(drawn(view), "q").rect
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(0, 0, action, top.centerX(), 56.5f, 0)
            view.dispatchTouchEvent(event)
            event.recycle()
        }

        assertEquals(listOf("a"), typed)
    }

    @Test
    fun functionKeysStandApartFromTheBoardOnEveryBuiltInTheme() {
        for (look in looks) {
            SkinChoice.of(context).choose(false, Look.Theme(look))
            val calls = drawn(keyboard())
            for (name in listOf("符", "123")) {
                val colour = face(calls, name).colour
                assertTrue("$look $name ${contrast(colour)}", contrast(colour) >= 1.25)
            }
        }
    }

    @Test
    @Config(qualifiers = "+night")
    fun functionKeysStandApartFromTheBoardInTheDarkToo() {
        val colour = face(drawn(keyboard()), "符").colour

        assertTrue("${contrast(colour)}", contrast(colour) >= 1.25)
    }

    @Test
    fun theBottomCommaAndPeriodWearTheLetterFace() {
        for (look in looks) {
            SkinChoice.of(context).choose(false, Look.Theme(look))
            val calls = drawn(keyboard())

            assertEquals(look, face(calls, "q").colour, face(calls, "，").colour)
            assertEquals(look, face(calls, "q").colour, face(calls, "。").colour)
        }
    }

    @Test
    fun aDesignedSkinKeepsItsOwnKeys() {
        fun columnBottom() = keyboard(KeyboardLayout.NINE_KEY).columnBounds(411, 241).bottom
        val themed = columnBottom()
        val id = checkNotNull(SkinLibrary.of(context).save("plain", SkinDesign()))
        SkinChoice.of(context).choose(false, Look.Design(id, SkinDesign()))

        assertEquals(themed - 2, columnBottom())
    }
}

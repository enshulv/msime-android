/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import androidx.core.graphics.ColorUtils
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.skin.BuiltInTheme
import app.msime.android.skin.Look
import app.msime.android.skin.SkinChoice
import app.msime.android.skin.ThemeColors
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
class KeyBorderColourTest {
    @Before
    fun theFunctionRowHasSeparateSymbolAndNumberKeys() {
        SettingsStore(
            RuntimeEnvironment.getApplication()
        ).raw().edit().putString(SettingKeys.AndroidSymbolNumberKeys.STORAGE, "separate").commit()
    }

    private val context get() = RuntimeEnvironment.getApplication()

    private fun border(on: Boolean, stroke: Boolean) {
        SettingsStore(context).setBool(SettingKeys.AndroidKeyBorder.STORAGE, on)
        SettingsStore(context).setBool(SettingKeys.AndroidKeyBorderStroke.STORAGE, stroke)
    }

    private fun keyboard() = KeyboardView(context).apply {
        setLayout(KeyboardLayout.QWERTY)
        measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        layout(0, 0, measuredWidth, measuredHeight)
    }

    private fun drawn(): List<String> {
        val calls = mutableListOf<String>()
        val canvas = object : Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)) {
            override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) {
                calls.add("${paint.style} ${paint.color} ${box(rect.left, rect.top, rect.right, rect.bottom)}")
            }

            override fun drawRoundRect(l: Float, t: Float, r: Float, b: Float, rx: Float, ry: Float, paint: Paint) {
                calls.add("${paint.style} ${paint.color} ${box(l, t, r, b)}")
            }

            override fun clipOutPath(path: Path): Boolean {
                val bounds = RectF().also { path.computeBounds(it, true) }
                calls.add("CUT 0 ${box(bounds.left, bounds.top, bounds.right, bounds.bottom)}")
                return true
            }
        }
        keyboard().draw(canvas)
        return calls
    }

    private fun box(l: Float, t: Float, r: Float, b: Float) = "$l,$t,$r,$b"

    private fun colour(call: String) = call.split(' ')[1].toInt()

    private fun behind(): Int {
        val palette = ThemeManager.keyboardPalette(context)
        val window = ColorUtils.compositeColors(palette.backgroundColor, Color.BLACK)
        return ColorUtils.compositeColors(palette.keyboardColor, window)
    }

    private fun contrast(colour: Int): Double =
        ColorUtils.calculateContrast(ColorUtils.compositeColors(colour, behind()), behind())

    private val looks = listOf(ThemeManager.KB_THEME_AUTO) + BuiltInTheme.entries.map { it.id }

    private val keys get() = KeyboardLayout.QWERTY.rows().sumOf { it.size }

    @Test
    fun theBorderAndItsStrokeStandOutFromTheKeyboardOnEveryBuiltInTheme() {
        for (look in looks) {
            SkinChoice.of(context).choose(false, Look.Theme(look))
            border(on = false, stroke = false)
            val plain = drawn()
            border(on = false, stroke = true)
            assertEquals(look, plain, drawn())

            for (stroke in listOf(false, true)) {
                border(on = true, stroke = stroke)
                val added = drawn().toMutableList()
                for (call in plain) assertTrue(look, added.remove(call))
                val marks = added.filterNot { it.startsWith("CUT") }
                assertTrue("$look stroke=$stroke", marks.size >= keys)
                val faintest = marks.minOf { contrast(colour(it)) }
                assertTrue("$look stroke=$stroke $faintest", faintest >= VISIBLE)
            }
        }
    }

    @Test
    fun theShadowIsNeverLaidUnderAFaceThatLetsItThrough() {
        SkinChoice.of(context).choose(false, Look.Theme("transparent_dark"))
        border(on = false, stroke = false)
        val faces = drawn().filter { Color.alpha(colour(it)) < 255 }.map { it.substringAfterLast(' ') }.toSet()
        border(on = true, stroke = false)
        val calls = drawn()

        assertTrue(faces.size >= keys / 2)
        for (face in faces) {
            val cut = calls.indexOf("CUT 0 $face")
            assertTrue(face, cut >= 0 && calls[cut + 1].substringAfterLast(' ') != face)
        }
    }

    @Test
    fun aThemeWhoseShadowAlreadyStandsOutKeepsIt() {
        for (theme in BuiltInTheme.entries) {
            val colours = theme.colors as? ThemeColors.Full ?: continue
            SkinChoice.of(context).choose(false, Look.Theme(theme.id))
            if (contrast(colours.keyShadow.toInt()) < VISIBLE) continue
            border(on = false, stroke = false)
            val plain = drawn().toSet()
            border(on = true, stroke = true)

            assertEquals(theme.id, setOf(colours.keyShadow.toInt()), (drawn() - plain).map(::colour).toSet())
        }
    }

    private companion object {
        const val VISIBLE = 1.4
    }
}

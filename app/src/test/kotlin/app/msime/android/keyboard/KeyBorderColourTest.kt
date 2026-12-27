/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.skin.BuiltInTheme
import app.msime.android.skin.Look
import app.msime.android.skin.SkinChoice
import app.msime.android.theme.ThemeManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class KeyBorderColourTest {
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
                calls.add("${paint.style} ${paint.color} $rect")
            }

            override fun drawRoundRect(l: Float, t: Float, r: Float, b: Float, rx: Float, ry: Float, paint: Paint) {
                calls.add("${paint.style} ${paint.color} $l $t $r $b")
            }
        }
        keyboard().draw(canvas)
        return calls
    }

    private fun colour(call: String) = call.split(' ')[1].toInt()

    private val looks = listOf(ThemeManager.KB_THEME_AUTO) + BuiltInTheme.entries.map { it.id }

    @Test
    fun turningTheBorderOrItsStrokeOnShowsOnEveryBuiltInTheme() {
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
                assertTrue("$look stroke=$stroke", added.size >= KeyboardLayout.QWERTY.rows().sumOf { it.size })
                assertTrue("$look stroke=$stroke", added.all { Color.alpha(colour(it)) != 0 })
            }
        }
    }

    @Test
    fun aThemeWithItsOwnShadowColourKeepsIt() {
        SkinChoice.of(context).choose(false, Look.Theme("material_light"))
        border(on = false, stroke = false)
        val plain = drawn().toSet()
        border(on = true, stroke = true)

        assertEquals(setOf(0xFFC0C3C4.toInt()), (drawn() - plain).map(::colour).toSet())
    }
}

/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.Window
import androidx.core.view.WindowCompat
import app.msime.android.R
import app.msime.android.skin.Look
import app.msime.android.skin.SkinChoice
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SkinSurfacesTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val context = ContextThemeWrapper(activity, R.style.Theme_Msime)
    private val window: Window = activity.window

    private fun painted(theme: String?): Pair<Int, Int> {
        SkinChoice.of(context).choose(false, theme?.let { Look.Theme(it) })
        val root = LayoutInflater.from(context).inflate(R.layout.ime_input, null)
        SkinSurfaces().apply(root, window)
        root.setPadding(0, 0, 0, 40)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 400, 400)
        var strip = 0
        root.background.setBounds(0, 0, 400, 400)
        root.background.draw(object : Canvas(Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)) {
            override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: Paint) {
                if (top == 360f && bottom == 400f) strip = paint.color
            }
        })
        @Suppress("DEPRECATION")
        return strip to window.navigationBarColor
    }

    private fun lightIcons(): Boolean =
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars

    @Test
    @Config(qualifiers = "night")
    fun theStripUnderTheKeyboardTakesTheKeyboardsColour() {
        val (strip, bar) = painted(null)

        assertEquals(strip, bar)
        assertEquals(255, strip ushr 24)
        assertEquals(false, lightIcons())
    }

    @Test
    fun aLightKeyboardGetsDarkNavigationIcons() {
        val (strip, bar) = painted("paper")

        assertEquals(0xFFE6E1D5.toInt(), strip)
        assertEquals(strip, bar)
        assertEquals(true, lightIcons())
    }
}

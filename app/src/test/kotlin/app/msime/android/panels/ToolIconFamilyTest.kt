/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import android.content.res.XmlResourceParser
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import app.msime.android.R
import app.msime.android.theme.ThemeManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val ANDROID = "http://schemas.android.com/apk/res/android"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class ToolIconFamilyTest {
    private fun viewport(drawable: Int): Float {
        val parser = RuntimeEnvironment.getApplication().resources.getXml(drawable)
        while (parser.next() != XmlResourceParser.START_TAG) Unit
        return parser.getAttributeFloatValue(ANDROID, "viewportWidth", 0f)
    }

    @Test
    fun everyToolbarImageComesFromTheSameIconFamily() {
        val tools = ToolbarTool.entries.mapNotNull { tool ->
            (tool.face(ToolStates()).icon as? ToolIcon.Image)?.let { tool.name to viewport(it.drawable) }
        }
        val fixed = listOf(
            "menu" to viewport(R.drawable.ic_material_more_horiz),
            "hide" to viewport(R.drawable.ic_material_expand_more),
            "voice" to viewport(R.drawable.ic_mic)
        )
        assertEquals(emptyList<Pair<String, Float>>(), (tools + fixed).filter { it.second != 24f })
    }

    private fun context() = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }

    @Test
    fun byDayTheIconsAreSofterThanTheLettersOnTheKeys() {
        val palette = ThemeManager.keyboardPalette(context())
        assertEquals(0xFF303031.toInt() to 0xFF1A1B20.toInt(), palette.icon to palette.keyText)
    }

    @Test
    @Config(qualifiers = "zh-rCN-w411dp-h800dp-night-mdpi")
    fun byNightTheIconsKeepTheColourOfTheLetters() {
        val palette = ThemeManager.keyboardPalette(context())
        assertEquals(palette.keyText, palette.icon)
    }

    @Test
    fun theSeparatorIsAHairline() {
        val bar = ToolbarView(context())
        bar.show(listOf(ToolbarTool.SETTINGS), 0, ToolStates())
        bar.measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(52, View.MeasureSpec.EXACTLY)
        )
        bar.layout(0, 0, 411, 52)
        val lines = ArrayList<Pair<Float, Float>>()
        bar.draw(
            object : Canvas() {
                override fun drawLine(startX: Float, startY: Float, stopX: Float, stopY: Float, paint: Paint) {
                    lines += paint.strokeWidth to stopY - startY + paint.strokeWidth
                }
            }
        )
        assertEquals(listOf(1f to 22f), lines)
    }
}

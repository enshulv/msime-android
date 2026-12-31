/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.RectF
import android.view.View
import app.msime.android.R
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.assertMatchesGolden
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class KeyboardGeometryTest {
    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }

    private fun geometry(view: KeyboardView): String {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val field = KeyboardView::class.java.getDeclaredField("keyRects").also { it.isAccessible = true }
        val rows = field.get(view) as List<*>
        return "height=${view.measuredHeight}\n" + rows.joinToString("") { row ->
            (row as List<*>).joinToString(" ", postfix = "\n") {
                val r = it as RectF
                listOf(r.left, r.top, r.right, r.bottom).joinToString(",") { edge -> edge.toRawBits().toString() }
            }
        }
    }

    @Test
    fun keyCellsMatchGolden() {
        SettingsStore(context).raw().edit().putString("android.symbol_number_keys", "combined").commit()
        val dump = listOf(
            0 to KeyboardLayout.QWERTY,
            1 to KeyboardLayout.NINE_KEY,
            3 to KeyboardLayout.ZHUYIN
        ).joinToString("") { (name, layout) ->
            val view = KeyboardView(context)
            view.setLayout(layout)
            "layout $name\n" + geometry(view)
        }
        assertMatchesGolden("keyboard-geometry", dump)
    }
}

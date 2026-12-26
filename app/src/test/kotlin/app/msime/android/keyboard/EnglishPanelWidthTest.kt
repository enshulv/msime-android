/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import app.msime.android.clipboard.ClipboardPanel
import app.msime.android.core.MenuPanel
import app.msime.android.core.PanelView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-rUS-w320dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EnglishPanelWidthTest {
    private val context get() = RuntimeEnvironment.getApplication()

    private val entries = listOf(
        R.string.chrome_chinese_punctuation to R.string.chrome_punctuation_hint,
        R.string.chrome_english_punctuation to R.string.chrome_punctuation_hint,
        R.string.chrome_full_width to R.string.chrome_width_hint,
        R.string.chrome_half_width to R.string.chrome_width_hint,
        R.string.chrome_traditional to R.string.chrome_script_hint,
        R.string.chrome_simplified to R.string.chrome_script_hint,
        R.string.chrome_symbols to R.string.chrome_symbols_hint,
        R.string.chrome_emoji to R.string.chrome_emoji_hint,
        R.string.chrome_clipboard to R.string.chrome_clipboard_hint,
        R.string.chrome_one_handed to R.string.chrome_one_handed_hint,
        R.string.chrome_edit_toolbar to R.string.chrome_edit_toolbar_hint,
        R.string.chrome_dictionary to R.string.chrome_dictionary_hint,
        R.string.chrome_settings to R.string.chrome_settings_hint,
        R.string.quick_modes to R.string.quick_modes_hint,
        R.string.quick_phrases to R.string.quick_phrases_example,
        R.string.quick_date to R.string.quick_date_example,
        R.string.quick_split to R.string.quick_split_example,
        R.string.quick_emoji to R.string.quick_emoji_example,
        R.string.quick_kaomoji to R.string.quick_kaomoji_example,
        R.string.quick_symbols to R.string.quick_symbols_example,
        R.string.quick_abbreviation to R.string.quick_abbreviation_example,
        R.string.quick_english to R.string.quick_english_example,
        R.string.quick_japanese to R.string.quick_japanese_example,
        R.string.quick_numbers to R.string.quick_numbers_example
    )

    private fun texts(view: View): List<TextView> = when (view) {
        is TextView -> listOf(view)
        is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun laidOut(view: View): List<TextView> {
        val width = (320 * context.resources.displayMetrics.density).toInt()
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(width * 2, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, width, width * 2)
        return texts(view).filter { it.visibility == View.VISIBLE && it.text.isNotEmpty() }
    }

    private fun cut(views: List<TextView>): List<String> = views.filter {
        it.paint.measureText(it.text.toString()) > it.width - it.paddingLeft - it.paddingRight
    }.map { it.text.toString() }

    @Test
    fun theMenuFitsTheNarrowestScreen() {
        val menu = MenuPanel(context)
        menu.setItems(
            entries.map { (title, hint) -> MenuPanel.Item(context.getString(title), context.getString(hint)) {} }
        )

        val shown = laidOut(menu)

        assertTrue(shown.size > entries.size)
        assertEquals(emptyList<String>(), cut(shown))
    }

    @Test
    fun thePanelButtonsFitTheNarrowestScreen() {
        val panel = PanelView(context)
        val clips = ClipboardPanel(context)

        for (view in listOf<View>(panel, clips)) {
            val buttons = laidOut(view).filter { it.lineCount == 1 }
            assertEquals(emptyList<String>(), cut(buttons))
        }
    }
}

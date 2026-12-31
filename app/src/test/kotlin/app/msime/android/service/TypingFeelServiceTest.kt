/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.View
import android.widget.TextView
import app.msime.android.R
import app.msime.android.data.GlyphFilter
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayout
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.panels.UnifiedPanelView
import app.msime.android.settings.SettingKeys
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class TypingFeelServiceTest {
    @Before
    fun drawEveryGlyph() {
        GlyphFilter.glyphs = { true }
    }

    @After
    fun askTheDeviceAgain() {
        GlyphFilter.glyphs = GlyphFilter.deviceGlyphs
    }

    private fun ServiceHarness.keys() = keyboardView.shownLayout.rows().flatten()

    private fun ServiceHarness.pressLabelled(action: KeyAction) {
        assertTrue("$action", keys().any { it.action == action })
        press(action)
    }

    @Test
    fun theNumberPageStaysUpUntilLettersAreAskedFor() {
        for (type in 0..3) {
            settingsPreferences().edit().clear().putInt(SettingKeys.AndroidKeyboardType.STORAGE, type)
                .putString(SettingKeys.AndroidSymbolNumberKeys.STORAGE, "combined").commit()
            val harness = ServiceHarness()
            val letters = harness.keyboardView.shownLayout

            harness.press(KeyAction.NumberPage)

            assertEquals("1234567890", harness.keys().take(10).joinToString("") { it.label })
            assertEquals(letters.heightDp, harness.keyboardView.shownLayout.heightDp, 0f)
            "42".forEach { harness.pressLabelled(KeyAction.Literal(it.toString())) }
            harness.pressLabelled(KeyAction.Punctuation('.'))
            assertEquals("42。", harness.committed.joinToString(""))
            assertTrue(harness.keys().any { it.action == KeyAction.Symbols })

            harness.pressLabelled(KeyAction.ModeLetters)

            assertEquals(letters, harness.keyboardView.shownLayout)
            harness.retire()
        }
    }

    @Test
    fun aDigitOfTheNumberPageWritesTheSpellingFirst() {
        val harness = ServiceHarness()
        harness.type("ni")
        harness.press(KeyAction.NumberPage)

        harness.press(KeyAction.Literal("1"))

        assertEquals("你1", harness.committed.joinToString(""))
        assertEquals("", harness.engine.raw())
        assertEquals(KeyboardLayout.NUMBER_PAGE.rows, harness.keyboardView.shownLayout.rows)
    }

    @Test
    fun holdingACommaWithoutAMenuTypesItAndOpensNoPanel() {
        val harness = ServiceHarness()

        harness.press(KeyAction.Punctuation(','), KeyboardLayouts.ACTION_LONG_PRESS)

        val panel = harness.unified.view as UnifiedPanelView
        assertEquals(View.GONE, (panel.parent as View).visibility)
        assertEquals(emptyList<String>(), harness.menu())
        assertEquals("，", harness.committed.joinToString(""))
    }

    private fun ServiceHarness.windowHeight(): Int {
        val root = keyboardView.rootView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2200, View.MeasureSpec.AT_MOST)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        return root.measuredHeight
    }

    @Test
    fun expandingTheCandidatesKeepsTheSpellingAndTheHeight() {
        val harness = ServiceHarness()
        harness.type("ni")
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val root = harness.keyboardView.rootView
        val before = harness.windowHeight()

        harness.openSurface(app.msime.android.ime.Surface.Expanded(null))

        assertEquals(before, harness.windowHeight())
        assertEquals(View.VISIBLE, root.findViewById<View>(R.id.preedit_chip).visibility)
        assertEquals(View.GONE, root.findViewById<View>(R.id.top_strip).visibility)
        assertEquals(View.VISIBLE, root.findViewById<View>(R.id.expanded_container).visibility)
    }
}

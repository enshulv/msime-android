/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import app.msime.android.editor.Editors
import app.msime.android.keyboard.KeyAction
import app.msime.android.settings.SettingKeys
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
class QuoteTurnAfterDeleteTest {
    private fun ServiceHarness.quote() = press(KeyAction.Punctuation('"'))

    private fun ServiceHarness.quoteDeleteQuote(): List<String> {
        val seen = mutableListOf<String>()
        quote()
        seen.add(screen)
        press(KeyAction.Delete)
        seen.add(screen)
        quote()
        seen.add(screen)
        return seen
    }

    private fun unpaired() {
        settingsPreferences().edit().putBoolean(SettingKeys.InputPairedPunctuation.STORAGE, false).commit()
    }

    @Test
    fun withPairingOffTheTurnStaysAfterABackspace() {
        unpaired()
        assertEquals(listOf("“", "", "”"), ServiceHarness(Editors.direct("")).quoteDeleteQuote())
    }

    @Test
    fun withTextAlreadyAfterTheCursorThePairIsTakenAndTypedAgain() {
        val harness = ServiceHarness(Editors.direct("后", 0))
        assertEquals(listOf("“”后", "后", "“”后"), harness.quoteDeleteQuote())
    }

    @Test
    fun inAFieldThatCannotBeCompletedTheTurnStaysAfterABackspace() {
        val harness = ServiceHarness(Editors.direct(""))
        harness.hidesTextAfter = true
        assertEquals(listOf("“", "", "”"), harness.quoteDeleteQuote())
    }

    @Test
    fun aHardwareQuoteKeepsItsTurnAfterABackspace() {
        unpaired()
        val harness = ServiceHarness(Editors.direct(""))
        harness.input.hardwarePunctuation('"', false, 0)
        harness.press(KeyAction.Delete)
        harness.input.hardwarePunctuation('"', false, 0)
        assertEquals("”", harness.screen)
    }

    @Test
    fun aDrawnQuoteFromAPanelDoesNotTakeATurn() {
        unpaired()
        val harness = ServiceHarness(Editors.direct(""))
        harness.input.picked("“")
        harness.press(KeyAction.Delete)
        harness.quote()
        assertEquals("“", harness.screen)
    }
}

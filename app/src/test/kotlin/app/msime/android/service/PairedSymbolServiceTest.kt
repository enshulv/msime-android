/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.text.InputType
import app.msime.android.editor.Editors
import app.msime.android.keyboard.KeyAction
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class PairedSymbolServiceTest {
    private val field = Editors.direct()

    private fun harness() = ServiceHarness(editor = field)

    private fun ServiceHarness.literal(text: String) {
        press(KeyAction.Literal(text))
        reportCursor()
    }

    private fun ServiceHarness.fromPanel(text: String) {
        press(KeyAction.Symbols)
        unified.onItemTap(0, text)
        reportCursor()
    }

    @Test
    fun aLiteralOpeningMarkGetsItsPartnerAndTheCursorSitsBetween() {
        for ((opening, closing) in listOf(
            "（" to "）", "【" to "】", "《" to "》", "「" to "」", "『" to "』", "〔" to "〕", "｛" to "｝",
            "“" to "”", "‘" to "’"
        )) {
            val own = Editors.direct()
            val keyboard = ServiceHarness(editor = own)
            keyboard.literal(opening)
            assertEquals("$opening|$closing", own.marked)
            keyboard.retire()
        }
    }

    @Test
    fun typingTheClosingMarkStepsOverTheOneThatIsThere() {
        val keyboard = harness()
        keyboard.literal("「")
        keyboard.literal("」")
        assertEquals("「」|", field.marked)
    }

    @Test
    fun deletingInAnEmptyPairTakesBothMarks() {
        val keyboard = harness()
        keyboard.literal("《")
        keyboard.press(KeyAction.Delete)
        assertEquals("|", field.marked)
    }

    @Test
    fun aSelectionIsWrappedByTheOpeningMark() {
        val field = Editors.direct("你好")
        val keyboard = ServiceHarness(editor = field)
        keyboard.selectText(0, 2)
        keyboard.literal("（")
        assertEquals("（你好）|", field.marked)
    }

    @Test
    fun aSymbolFromThePanelGetsItsPartner() {
        val keyboard = harness()
        keyboard.fromPanel("【")
        assertEquals("【|】", field.marked)
    }

    @Test
    fun aPairDrawnOnOneEntryIsTypedOnceWithTheCursorInside() {
        val keyboard = harness()
        keyboard.fromPanel("“”")
        assertEquals("“|”", field.marked)
    }

    @Test
    fun anEnglishBracketGetsItsPartnerAndAQuoteAfterALetterDoesNot() {
        val keyboard = harness()
        keyboard.press(KeyAction.Language)
        keyboard.literal("[")
        assertEquals("[|]", field.marked)
        keyboard.literal("a")
        keyboard.literal("'")
        assertEquals("[a'|]", field.marked)
    }

    @Test
    fun aPasswordFieldGetsNoPartner() {
        val keyboard = harness()
        keyboard.enterField(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        keyboard.literal("(")
        assertEquals("(|", field.marked)
    }

    @Test
    fun anAddressFieldGetsNoPartner() {
        val keyboard = harness()
        keyboard.enterField(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        keyboard.literal("(")
        assertEquals("(|", field.marked)
    }

    @Test
    fun aStoredOffStaysOff() {
        settingsPreferences().edit().putBoolean("opt_paired_punctuation", false).commit()
        val keyboard = harness()
        keyboard.literal("（")
        assertEquals("（|", field.marked)
    }
}

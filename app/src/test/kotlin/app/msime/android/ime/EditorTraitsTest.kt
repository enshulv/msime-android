/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorTraitsTest {
    @Test
    fun everyKindOfPasswordFieldIsAPassword() {
        val passwords = listOf(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        )
        for (inputType in passwords) assertTrue("input type $inputType", EditorTraits.isPassword(inputType))
    }

    @Test
    fun textPasswordVariationsArePasswords() {
        val variations = listOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        )
        for (variation in variations) {
            assertTrue(EditorTraits.isPassword(InputType.TYPE_CLASS_TEXT or variation))
        }
    }

    @Test
    fun enterIconFollowsTheEditorAction() {
        val icons = mapOf(
            EditorInfo.IME_ACTION_SEARCH to "search",
            EditorInfo.IME_ACTION_SEND to "send",
            EditorInfo.IME_ACTION_NEXT to "next",
            EditorInfo.IME_ACTION_GO to "go",
            EditorInfo.IME_ACTION_DONE to "enter"
        )
        for ((action, icon) in icons) {
            assertEquals(icon, EditorTraits.enterIcon(InputType.TYPE_CLASS_TEXT, action))
        }
    }

    @Test
    fun otherTextVariationsAreNotPasswords() {
        val variations = listOf(
            InputType.TYPE_TEXT_VARIATION_NORMAL,
            InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_EMAIL_SUBJECT,
            InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE,
            InputType.TYPE_TEXT_VARIATION_LONG_MESSAGE,
            InputType.TYPE_TEXT_VARIATION_PERSON_NAME,
            InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT,
            InputType.TYPE_TEXT_VARIATION_FILTER,
            InputType.TYPE_TEXT_VARIATION_PHONETIC,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
        )
        for (variation in variations) {
            val inputType = InputType.TYPE_CLASS_TEXT or variation or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            assertFalse("variation $variation", EditorTraits.isPassword(inputType))
        }
    }

    @Test
    fun numberPasswordsArePasswordsAndOtherClassesAreNot() {
        val number = InputType.TYPE_CLASS_NUMBER
        assertTrue(EditorTraits.isPassword(number or InputType.TYPE_NUMBER_VARIATION_PASSWORD))
        assertFalse(EditorTraits.isPassword(number or InputType.TYPE_NUMBER_FLAG_DECIMAL))
        val datetime = InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_DATE
        assertFalse(EditorTraits.isPassword(datetime))
        assertFalse(EditorTraits.isPassword(InputType.TYPE_CLASS_PHONE))
    }

    @Test
    fun onlyAWebEditFieldGetsTheSearchIconWithoutASearchAction() {
        val webEdit = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT
        assertEquals("search", EditorTraits.enterIcon(webEdit, EditorInfo.IME_ACTION_UNSPECIFIED))
        val email = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        assertEquals("next", EditorTraits.enterIcon(email, EditorInfo.IME_ACTION_NEXT))
        val message = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE
        assertEquals("send", EditorTraits.enterIcon(message, EditorInfo.IME_ACTION_SEND))
    }

    @Test
    fun whatMayBeDoneToTypedTextDependsOnTheField() {
        val text = InputType.TYPE_CLASS_TEXT
        val cases = mapOf(
            text to TextPolicy.FULL,
            text or InputType.TYPE_TEXT_FLAG_MULTI_LINE to TextPolicy.FULL,
            text or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS to TextPolicy.NO_REWRITE,
            text or InputType.TYPE_TEXT_VARIATION_PASSWORD to TextPolicy.LITERAL,
            text or InputType.TYPE_TEXT_VARIATION_URI to TextPolicy.LITERAL,
            text or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS to TextPolicy.LITERAL,
            text or InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS to TextPolicy.LITERAL,
            InputType.TYPE_CLASS_NUMBER to TextPolicy.LITERAL,
            InputType.TYPE_CLASS_PHONE to TextPolicy.LITERAL,
            InputType.TYPE_NULL to TextPolicy.LITERAL
        )
        for ((inputType, expected) in cases) assertEquals("$inputType", expected, EditorTraits.textPolicy(inputType))
    }
}

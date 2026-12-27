/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.KeyEvent
import app.msime.android.editor.Editors
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DeleteOneCharacterTest {
    private fun left(text: String, gesture: Int = KeyboardLayouts.ACTION_TAP): String {
        val field = Editors.direct(text)
        ServiceHarness(editor = field).press(KeyAction.Delete, gesture)
        return field.text
    }

    @Test
    fun oneDeleteTakesOneCharacterAsTheUserSeesIt() {
        val characters = listOf(
            "a",
            "中",
            "\uD83D\uDE00",
            "\uD83D\uDC4D\uD83C\uDFFD",
            "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67",
            "\uD83C\uDDE8\uD83C\uDDF3",
            "\u2764\uFE0F",
            "e\u0301"
        )
        for (character in characters) {
            assertEquals(character, "好$character", left("好$character$character"))
        }
    }

    @Test
    fun aLongPressRepeatKeepsToTheSameBoundaries() {
        val field = Editors.direct("\uD83D\uDE00\uD83C\uDDE8\uD83C\uDDF3")
        val keyboard = ServiceHarness(editor = field)
        keyboard.press(KeyAction.Delete)
        keyboard.press(KeyAction.Delete)
        assertEquals("", field.text)
    }

    @Test
    fun aSelectionIsWhatGetsDeleted() {
        val field = Editors.direct("abcdef")
        val keyboard = ServiceHarness(editor = field)
        field.select(1, 4)
        keyboard.press(KeyAction.Delete)
        assertEquals("aef", field.text)
    }

    @Test
    fun anEditorThatShowsNoTextGetsTheDeleteKey() {
        val keyboard = ServiceHarness()
        keyboard.press(KeyAction.Delete)
        assertEquals(listOf("key ${KeyEvent.KEYCODE_DEL}"), keyboard.edits)
    }
}

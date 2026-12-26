/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import app.msime.android.R
import app.msime.android.keyboard.SwipeTable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class SwipeSymbolEditorViewTest {
    private val context = Robolectric.buildActivity(Activity::class.java).setup().get()
        .apply { setTheme(R.style.Theme_Msime) }
    private val saved = mutableListOf<Map<String, String>>()
    private val editor = SwipeSymbolEditorView(context).apply {
        onChanged = saved::add
        show(SwipeTable(emptyMap()), chinesePunctuation = true)
    }

    private fun View.all(): List<View> {
        val group = this as? ViewGroup ?: return listOf(this)
        return listOf(this) + (0 until group.childCount).flatMap { group.getChildAt(it).all() }
    }

    private fun open(letter: String): AlertDialog {
        editor.all().first { it.contentDescription?.startsWith("$letter ") == true }.performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        return ShadowDialog.getLatestDialog() as AlertDialog
    }

    private fun AlertDialog.input() = window!!.decorView.all().filterIsInstance<EditText>().single()

    private fun AlertDialog.press(which: Int) {
        getButton(which).performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    @Test
    fun everyLetterHasAKeyShowingItsSymbol() {
        val keys = editor.all().mapNotNull { it.contentDescription?.toString() }
        assertEquals(26, keys.size)
        assertEquals("a @", keys.first { it.startsWith("a ") })
    }

    @Test
    fun aKeyCanBeSetClearedAndRestored() {
        open("a").apply { input().setText(";") }.press(AlertDialog.BUTTON_POSITIVE)
        open("q").press(AlertDialog.BUTTON_NEUTRAL)
        open("a").press(AlertDialog.BUTTON_NEGATIVE)
        assertEquals(listOf(mapOf("a" to ";"), mapOf("a" to ";", "q" to ""), mapOf("q" to "")), saved)
    }

    @Test
    fun moreThanOneCharacterOrBlankCannotBeConfirmed() {
        val dialog = open("a")
        dialog.input().setText("ab")
        assertFalse(dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled)
        dialog.input().setText(" ")
        assertFalse(dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled)
    }

    @Test
    fun restoreAllEmptiesTheTable() {
        editor.show(SwipeTable(mapOf("a" to ";")), chinesePunctuation = false)
        editor.all().first { it is android.widget.TextView && it.text.toString() == "全部恢复默认" }.performClick()
        assertEquals(listOf(emptyMap<String, String>()), saved)
    }
}

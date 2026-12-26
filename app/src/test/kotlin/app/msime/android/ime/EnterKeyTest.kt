/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.app.Activity
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.EditText
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EnterKeyTest {
    private val calls = mutableListOf<String>()

    private val connection = Proxy.newProxyInstance(
        InputConnection::class.java.classLoader,
        arrayOf(InputConnection::class.java)
    ) { _, method, args ->
        val first = args?.firstOrNull()
        if (first is KeyEvent) {
            if (first.action == KeyEvent.ACTION_DOWN) calls.add("key ${first.keyCode}")
        } else {
            calls.add("${method.name} $first")
        }
        method.returnType == Boolean::class.javaPrimitiveType
    } as InputConnection

    private fun describedBy(inputType: Int, imeOptions: Int): EditorInfo {
        val field = EditText(Robolectric.buildActivity(Activity::class.java).setup().get())
        field.inputType = inputType
        field.imeOptions = imeOptions
        return EditorInfo().also { field.onCreateInputConnection(it) }
    }

    private fun enterOn(info: EditorInfo): List<String> {
        EditorGateway({ connection }, { info }).enter()
        return calls
    }

    private val multiLine = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
    private val newLine = listOf("key ${KeyEvent.KEYCODE_ENTER}")

    @Test
    fun aMultiLineMessageBoxGetsANewLineInsteadOfBeingSent() {
        val info = describedBy(multiLine, EditorInfo.IME_ACTION_SEND)
        assertEquals(newLine, enterOn(info))
        assertEquals("enter", EditorTraits.enterIcon(info.inputType, info.imeOptions))
    }

    @Test
    fun aMultiLineBoxWithUnrelatedOptionsGetsANewLineInsteadOfClosing() =
        assertEquals(newLine, enterOn(describedBy(multiLine, EditorInfo.IME_FLAG_NO_EXTRACT_UI)))

    @Test
    fun aSingleLineBoxStillRunsItsAction() {
        val info = describedBy(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_SEND)
        assertEquals(listOf("performEditorAction ${EditorInfo.IME_ACTION_SEND}"), enterOn(info))
        assertEquals("send", EditorTraits.enterIcon(info.inputType, info.imeOptions))
    }
}

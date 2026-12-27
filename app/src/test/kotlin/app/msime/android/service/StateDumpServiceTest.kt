/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.content.pm.ApplicationInfo
import android.text.InputType
import android.view.inputmethod.EditorInfo
import app.msime.android.keyboard.KeyAction
import java.io.FileDescriptor
import java.io.PrintWriter
import java.io.StringWriter
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StateDumpServiceTest {
    private fun harness(inputType: Int = InputType.TYPE_CLASS_TEXT, debuggable: Boolean = true) =
        ServiceHarness(inputType).also {
            val info = it.service.applicationInfo
            info.flags = if (debuggable) {
                info.flags or ApplicationInfo.FLAG_DEBUGGABLE
            } else {
                info.flags and ApplicationInfo.FLAG_DEBUGGABLE.inv()
            }
        }

    private fun ServiceHarness.dumpLine(): String? {
        val written = StringWriter()
        PrintWriter(written).use { service.dump(FileDescriptor(), it, emptyArray()) }
        return written.toString().lines().singleOrNull { it.startsWith("MSIME-DUMP ") }
    }

    private fun ServiceHarness.state() = JSONObject(dumpLine()!!.removePrefix("MSIME-DUMP "))

    private fun JSONObject.candidates(): List<String> =
        getJSONArray("candidates").let { array -> List(array.length()) { array.getString(it) } }

    private fun JSONObject.assertNothingShown() {
        assertEquals("", getString("preedit"))
        assertEquals(emptyList<String>(), candidates())
        assertEquals(-1, getInt("highlight"))
        assertEquals(0, getInt("page"))
    }

    @Test
    fun composingShowsTheReadingAndTheFirstPage() {
        val keyboard = harness()

        keyboard.type("nihao")
        val state = keyboard.state()

        assertEquals("nihao", state.getString("preedit").filter { it.isLetter() })
        assertEquals("你好", state.candidates().first())
        assertEquals(0, state.getInt("highlight"))
        assertEquals(0, state.getInt("page"))
    }

    @Test
    fun turningThePageReportsTheCandidatesNowOnScreen() {
        val keyboard = harness()
        keyboard.type("shi")
        val first = keyboard.state().candidates()

        keyboard.candidateStrip.nextPage()
        val second = keyboard.state()

        assertEquals(1, second.getInt("page"))
        assertEquals(-1, second.getInt("highlight"))
        assertTrue(second.candidates().isNotEmpty())
        assertTrue(second.candidates() != first)
    }

    @Test
    fun nothingIsReportedWhenNothingIsBeingComposed() {
        val keyboard = harness()
        keyboard.type("ni")
        keyboard.press(KeyAction.Space)

        keyboard.state().assertNothingShown()
    }

    @Test
    fun passwordFieldsReportNothing() {
        val keyboard = harness(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)

        keyboard.type("ni")

        keyboard.state().assertNothingShown()
    }

    private fun ServiceHarness.askForNoLearning() {
        val info = service.currentInputEditorInfo
        info.imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        service.onStartInput(info, false)
    }

    @Test
    fun appsThatAskForNoLearningReportNothing() {
        val keyboard = harness()
        keyboard.askForNoLearning()

        keyboard.type("nihao")

        keyboard.state().assertNothingShown()
    }

    @Test
    fun nothingIsReportedOnceTheEditorIsFinished() {
        val keyboard = harness()
        keyboard.askForNoLearning()
        keyboard.type("nihao")

        keyboard.service.onFinishInput()

        keyboard.state().assertNothingShown()
    }

    @Test
    fun releaseBuildsWriteNoStateAtAll() {
        val keyboard = harness(debuggable = false)

        keyboard.type("nihao")

        assertNull(keyboard.dumpLine())
    }
}

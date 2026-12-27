/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.core.MenuPanel
import app.msime.android.core.MsimeEngine
import app.msime.android.data.GlyphFilter
import app.msime.android.engine.Departure
import app.msime.android.engine.EngineScheme
import app.msime.android.engine.enterMode
import app.msime.android.engine.leave
import app.msime.android.service.ServiceHarness
import app.msime.android.service.hardwareInput
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QuickModeTableTest {
    @Before
    fun drawEveryGlyph() {
        GlyphFilter.glyphs = { true }
    }

    @After
    fun askTheDeviceAgain() {
        GlyphFilter.glyphs = GlyphFilter.deviceGlyphs
    }

    private fun texts(view: View): List<String> = when (view) {
        is TextView -> listOf(view.text.toString())
        is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun keyboardCells(letter: Char): String {
        val plain = QuickModeState()
        val menu = QuickModeState().also { it.enteredFromMenu(letter) }
        val asked = QuickModeState().also { it.showLetters() }
        val preedit = letter.toString()
        return "$letter: ${plain.keyboard(letter, preedit)} ${menu.keyboard(letter, preedit)} " +
            "${asked.keyboard(letter, preedit)} ${plain.keyboard(letter, "${letter}a")} " +
            "${QuickModeState.codeFor(letter, "1")}"
    }

    @Test
    fun keyboardAndSwipeCodeOfEveryLetter() {
        assertEquals(KEYBOARDS, ('A'..'Z').joinToString("\n") { keyboardCells(it) })
    }

    @Test
    fun menuRowsAndRecentRecordingOfEveryMode() {
        val harness = ServiceHarness()
        val engine = harness.engine
        for (key in SWITCHES) engine.setOptionByKey("utility.$key", 1)
        val remembered = mutableListOf<String>()
        var inputMode = MsimeEngine.MODE_CHINESE
        val hardware = { harness.service.hardwareInput }
        val modes =
            QuickModes(
                { engine },
                { inputMode },
                {},
                hardware,
                {},
                {},
                remembered::add,
                harness.service
            )
        val panel = MenuPanel(harness.service)
        val seen = mutableListOf<String>()
        fun menu(name: String) {
            modes.menuItem(panel)?.action?.invoke()
            seen.add("$name ${texts(panel).drop(1).joinToString("|")}")
        }
        for (scheme in listOf(EngineScheme.QUANPIN, EngineScheme.SHUANGPIN)) {
            engine.setScheme(scheme)
            menu("chinese${scheme.id}")
        }
        engine.setScheme(EngineScheme.QUANPIN)
        for ((letter, code) in SAMPLES) {
            engine.leave(Departure.CANCELLED)
            engine.enterMode(letter)
            code.forEach { engine.inputLetter(it) }
            modes.viewUpdated()
            val first = engine.candidates().firstOrNull()
            remembered.clear()
            first?.let { modes.committed(it.text) }
            seen.add("recent $letter ${first != null} ${remembered.size}")
        }
        engine.leave(Departure.CANCELLED)
        inputMode = MsimeEngine.MODE_JAPANESE
        engine.setMode(inputMode)
        menu("japanese")
        assertEquals(MENUS, seen.joinToString("\n"))
    }

    private companion object {
        val SWITCHES = listOf(
            "date_time_mode",
            "emoji_mode",
            "jianpin_mode",
            "kaomoji_mode",
            "quick_phrase",
            "r_mode",
            "radical_mode",
            "symbol_mode",
            "v_mode",
            "y_mode"
        )
        val SAMPLES = listOf(
            'E' to "xiaolian",
            'M' to "haixiu",
            'S' to "xl",
            'T' to "rq",
            'U' to "ririri",
            'Y' to "hello"
        )
        const val KEYBOARDS =
            "A: LETTERS LETTERS LETTERS LETTERS null\n" +
                "B: LETTERS LETTERS LETTERS LETTERS null\n" +
                "C: LETTERS LETTERS LETTERS LETTERS null\n" +
                "D: LETTERS LETTERS LETTERS LETTERS null\n" +
                "E: LETTERS LETTERS LETTERS LETTERS null\n" +
                "F: LETTERS LETTERS LETTERS LETTERS null\n" +
                "G: LETTERS LETTERS LETTERS LETTERS null\n" +
                "H: LETTERS LETTERS LETTERS LETTERS null\n" +
                "I: LETTERS LETTERS LETTERS LETTERS null\n" +
                "J: LETTERS LETTERS LETTERS LETTERS null\n" +
                "K: LETTERS LETTERS LETTERS LETTERS null\n" +
                "L: LETTERS LETTERS LETTERS LETTERS null\n" +
                "M: LETTERS LETTERS LETTERS LETTERS null\n" +
                "N: LETTERS LETTERS LETTERS LETTERS null\n" +
                "O: LETTERS LETTERS LETTERS LETTERS null\n" +
                "P: LETTERS LETTERS LETTERS LETTERS null\n" +
                "Q: LETTERS LETTERS LETTERS LETTERS null\n" +
                "R: LETTERS LETTERS LETTERS LETTERS null\n" +
                "S: LETTERS LETTERS LETTERS LETTERS null\n" +
                "T: DATE_TIME DATE_TIME LETTERS LETTERS 1\n" +
                "U: LETTERS LETTERS LETTERS LETTERS null\n" +
                "V: null NUMBERS null null 1\n" +
                "W: LETTERS LETTERS LETTERS LETTERS null\n" +
                "X: LETTERS LETTERS LETTERS LETTERS null\n" +
                "Y: LETTERS LETTERS LETTERS LETTERS null\n" +
                "Z: LETTERS LETTERS LETTERS LETTERS null"
        const val MENUS =
            "chinese0 收起|临时日语 R|例 Rka → か|数字与算式 V|例 V123|快捷短语 K|例 Kyx|日期时间 T|例 Trq、T12/25|拆字 U|例 Uririri → 晶|" +
                "Emoji E|例 Exiaolian|颜文字 M|例 Mhaixiu|符号 S|例 Sxl → α|临时英文 Y|例 Yhello\n" +
                "chinese1 收起|临时日语 R|例 Rka → か|数字与算式 V|例 V123|快捷短语 K|例 Kyx|日期时间 T|例 Trq、T12/25|拆字 U|例 Uririri → 晶|" +
                "Emoji E|例 Exiaolian|颜文字 M|例 Mhaixiu|符号 S|例 Sxl → α|超级简拼 J|例 Jvg → 中国|临时英文 Y|例 Yhello\n" +
                "recent E true 1\n" +
                "recent M true 1\n" +
                "recent S true 1\n" +
                "recent T true 0\n" +
                "recent U true 0\n" +
                "recent Y true 0\n" +
                "japanese 收起|临时拼音 R|例 Rka → か"
    }
}

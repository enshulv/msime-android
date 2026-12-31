/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.engine.LanguageModel
import app.msime.android.engine.useLanguageModel
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.Landing
import app.msime.android.keyboard.Neighbour
import app.msime.android.service.ServiceHarness
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GridLandingTest {
    private val model = LanguageModel.open("src/main/assets/model/sc.lm")!!

    @After
    fun release() = model.close()

    private fun firstAfter(
        codes: String,
        struck: Int,
        beside: Landing?,
        press: ServiceHarness.(Char, Landing?) -> Unit
    ) = ServiceHarness().run {
        engine.useLanguageModel(model)
        useEngineScheme(NINE_KEY_SCHEME)
        codes.forEachIndexed { at, code -> press(code, beside.takeIf { at == struck }) }
        engine.candidates().first().text
    }

    private val digit: ServiceHarness.(Char, Landing?) -> Unit =
        { code, landing -> input.digit(code, KeyboardLayouts.ACTION_TAP, landing) }

    @Test
    fun aDigitKeyHandsItsLandingToTheEngine() {
        val beside = Landing(listOf(Neighbour('9', 100)))
        assertEquals("我们喜欢", firstAfter(STRUCK, AT, beside, digit))
        assertNotEquals("我们喜欢", firstAfter(STRUCK, AT, null, digit))
    }

    @Test
    fun aGroupedKeyHandsItsLandingToTheEngine() {
        val beside = Landing(listOf(Neighbour('q', 100)))
        val group: ServiceHarness.(Char, Landing?) -> Unit = { code, landing ->
            input.grid(KeyAction.Group(code.toString()), KeyboardLayouts.ACTION_TAP, landing)
        }
        val meant = ServiceHarness().run {
            engine.useLanguageModel(model)
            useEngineScheme(NINE_KEY_SCHEME)
            engine.setGrid(FOURTEEN_KEY_GRID)
            "eomebzuguab".forEachIndexed { at, code -> group(code, beside.takeIf { at == AT }) }
            engine.candidates().first().text
        }
        assertEquals("我们喜欢", meant)
    }

    private companion object {
        const val NINE_KEY_SCHEME = 2
        const val FOURTEEN_KEY_GRID = 1
        const val STRUCK = "66636944826"
        const val AT = 0
    }
}

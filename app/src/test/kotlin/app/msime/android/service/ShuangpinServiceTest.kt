package app.msime.android.service

import app.msime.android.keyboard.KeyAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShuangpinServiceTest {
    private fun shuangpin(layout: Int, fullInField: Boolean = false) {
        settingsPreferences().edit()
            .putInt("chinese_scheme", 1)
            .putInt("shuangpin_scheme", layout)
            .putBoolean("appearance.tsf_preedit_shuangpin_quanpin", fullInField)
            .commit()
    }

    @Test
    fun theFullPinyinPreeditReachesTheEditor() {
        shuangpin(0, fullInField = true)
        settingsPreferences().edit().putString("appearance.field_preedit_style", "pinyin").commit()
        val keyboard = ServiceHarness()
        keyboard.type("nihc")
        assertEquals("setComposingText ni'hao", keyboard.edits.last())
    }

    @Test
    fun theTypedKeysAreSplitBySyllableInTheEditorByDefault() {
        shuangpin(0)
        val keyboard = ServiceHarness()
        keyboard.type("nihc")
        assertEquals("setComposingText ni'hc", keyboard.edits.last())
    }

    private fun ServiceHarness.bar() =
        rootView.findViewById<app.msime.android.keyboard.PreeditChip>(app.msime.android.R.id.preedit_chip).getText()

    @Test
    fun eachPlaceShowsItsOwnFormOfTheSameKeys() {
        val field = "appearance.field_preedit_style"
        val bar = "appearance.candidate_window_preedit_style"
        val fieldFull = "appearance.tsf_preedit_shuangpin_quanpin"
        val barFull = "appearance.candidate_window_preedit_full_pinyin"
        val wanted = mapOf(
            ("raw" to false) to "nihc",
            ("raw" to true) to "nihao",
            ("pinyin" to false) to "ni'hc",
            ("pinyin" to true) to "ni'hao"
        )
        for ((inField, shownInField) in wanted) {
            for ((onBar, shownOnBar) in wanted) {
                shuangpin(0)
                settingsPreferences().edit()
                    .putString(field, inField.first).putBoolean(fieldFull, inField.second)
                    .putString(bar, onBar.first).putBoolean(barFull, onBar.second)
                    .commit()
                val keyboard = ServiceHarness()
                keyboard.type("nihc")
                assertEquals("setComposingText $shownInField", keyboard.edits.last())
                assertEquals(shownOnBar, keyboard.bar())
            }
        }
    }

    @Test
    fun aSemicolonThatFinishesASyllableGoesToTheEngine() {
        shuangpin(3)
        val keyboard = ServiceHarness()
        keyboard.type("n")
        keyboard.press(KeyAction.Punctuation(';'))
        assertEquals("n;", keyboard.engine.raw())
        assertTrue(keyboard.committed.isEmpty())
    }

    @Test
    fun aSemicolonTheEngineRefusesIsStillPunctuation() {
        shuangpin(0)
        val keyboard = ServiceHarness()
        keyboard.type("n")
        keyboard.press(KeyAction.Punctuation(';'))
        assertTrue(keyboard.committed.single().endsWith("；"))
    }
}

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
    private fun shuangpin(layout: Int, preedit: String) {
        settingsPreferences().edit()
            .putInt("chinese_scheme", 1)
            .putInt("shuangpin_scheme", layout)
            .putString("input.shuangpin_preedit_mode", preedit)
            .commit()
    }

    @Test
    fun theFullPinyinPreeditReachesTheEditor() {
        shuangpin(0, "quanpin")
        settingsPreferences().edit().putString("appearance.inline_preedit_style", "pinyin").commit()
        val keyboard = ServiceHarness()
        keyboard.type("nihc")
        assertEquals("setComposingText ni'hao", keyboard.edits.last())
    }

    @Test
    fun theTypedKeysStayInTheEditorByDefault() {
        shuangpin(0, "shuangpin")
        val keyboard = ServiceHarness()
        keyboard.type("nihc")
        assertEquals("setComposingText nihc", keyboard.edits.last())
    }

    @Test
    fun aSemicolonThatFinishesASyllableGoesToTheEngine() {
        shuangpin(3, "shuangpin")
        val keyboard = ServiceHarness()
        keyboard.type("n")
        keyboard.press(KeyAction.Punctuation(';'))
        assertEquals("n;", keyboard.engine.raw())
        assertTrue(keyboard.committed.isEmpty())
    }

    @Test
    fun aSemicolonTheEngineRefusesIsStillPunctuation() {
        shuangpin(0, "shuangpin")
        val keyboard = ServiceHarness()
        keyboard.type("n")
        keyboard.press(KeyAction.Punctuation(';'))
        assertTrue(keyboard.committed.single().endsWith("；"))
    }
}

package app.msime.android.ime

import app.msime.android.core.MsimeEngine
import app.msime.android.keyboard.KeyboardLayout
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertSame
import org.junit.Test

class KeyboardChoiceTest {
    private fun choose(
        type: Int,
        direct: Boolean = false,
        mode: Int = MsimeEngine.MODE_CHINESE,
        zhuyin: Boolean = false
    ) = layoutFor(direct, mode, type, zhuyin)

    @Test
    fun eachKeyboardTypeDrawsItsOwnKeys() {
        assertSame(KeyboardLayout.QWERTY, choose(SettingsStore.KEYBOARD_26))
        assertSame(KeyboardLayout.NINE_KEY, choose(SettingsStore.KEYBOARD_9))
        assertSame(KeyboardLayout.FOURTEEN_KEY, choose(SettingsStore.KEYBOARD_14))
        assertSame(KeyboardLayout.EIGHTEEN_KEY, choose(SettingsStore.KEYBOARD_18))
    }

    @Test
    fun directInputAlwaysUsesTheFullKeyboard() {
        assertSame(KeyboardLayout.QWERTY, choose(SettingsStore.KEYBOARD_14, direct = true))
    }

    @Test
    fun japaneseNeedsEveryLetterKey() {
        assertSame(KeyboardLayout.ROMAJI, choose(SettingsStore.KEYBOARD_14, mode = MsimeEngine.MODE_JAPANESE))
    }

    @Test
    fun zhuyinOnlyReplacesTheFullKeyboard() {
        assertSame(KeyboardLayout.ZHUYIN, choose(SettingsStore.KEYBOARD_26, zhuyin = true))
        assertSame(KeyboardLayout.EIGHTEEN_KEY, choose(SettingsStore.KEYBOARD_18, zhuyin = true))
    }
}

package app.msime.android.service

import app.msime.android.keyboard.KeyAction
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GridKeyboardTest {
    private fun harness(type: Int): ServiceHarness {
        settingsPreferences().edit().putInt(SettingKeys.AndroidKeyboardType.STORAGE, type).commit()
        return ServiceHarness()
    }

    private fun ServiceHarness.press(vararg groups: String) = groups.forEach { press(KeyAction.Group(it)) }

    @Test
    fun fourteenKeysTypeChinese() {
        val keyboard = harness(SettingsStore.KEYBOARD_14)
        keyboard.press("bn", "ui", "gh", "as", "op")
        val offered = keyboard.engine.candidates().map { it.text }
        assertTrue(offered.toString(), "你好" in offered)
        keyboard.service.onCandidateSelected(offered.indexOf("你好"))
        assertEquals(listOf("你好"), keyboard.committed)
    }

    @Test
    fun eighteenKeysTypeChinese() {
        val keyboard = harness(SettingsStore.KEYBOARD_18)
        keyboard.press("bn", "io", "h", "a", "io")
        keyboard.press(KeyAction.Space)
        assertEquals(listOf("你好"), keyboard.committed)
    }
}

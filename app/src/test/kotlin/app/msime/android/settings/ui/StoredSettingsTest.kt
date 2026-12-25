package app.msime.android.settings.ui

import app.msime.android.settings.SettingCatalog
import app.msime.android.testing.FakePreferences
import org.junit.Assert.assertEquals
import org.junit.Test

class StoredSettingsTest {
    private val preferences = FakePreferences()

    private fun entry(key: String) = SettingCatalog.entries.first { it.key == key }

    private fun read(key: String) = StoredSettings.read(preferences, entry(key))

    @Test
    fun anAbsentValueReadsAsTheDefault() {
        assertEquals(true, read("android.learning"))
        assertEquals(300L, read("android.long_press_delay"))
        assertEquals(0, read("input.schema"))
        assertEquals(false, read("input.character_set"))
        assertEquals("system", read("network.proxy_mode"))
        assertEquals("", read("network.proxy_server"))
    }

    @Test
    fun aNumberOutsideTheRangeIsClamped() {
        preferences.values["long_press_delay"] = 9000
        assertEquals(700L, read("android.long_press_delay"))
        preferences.values["long_press_delay"] = -5
        assertEquals(100L, read("android.long_press_delay"))
    }

    @Test
    fun anUnknownChoiceReadsAsTheDefault() {
        preferences.values["chinese_scheme"] = 99
        assertEquals(0, read("input.schema"))
        preferences.values["network.proxy_mode"] = "socks"
        assertEquals("system", read("network.proxy_mode"))
    }

    @Test
    fun aValueOfTheWrongTypeReadsAsTheDefault() {
        preferences.values["opt_learning"] = "yes"
        preferences.values["long_press_delay"] = true
        assertEquals(true, read("android.learning"))
        assertEquals(300L, read("android.long_press_delay"))
    }

    @Test
    fun writingKeepsThePublishedStorageTypes() {
        StoredSettings.write(preferences, entry("android.long_press_delay"), 450L)
        StoredSettings.write(preferences, entry("input.schema"), 2)
        StoredSettings.write(preferences, entry("input.character_set"), true)
        StoredSettings.write(preferences, entry("network.proxy_mode"), "none")
        StoredSettings.write(preferences, entry("android.fuzzy_rules"), 5)
        assertEquals(
            mapOf(
                "long_press_delay" to 450,
                "chinese_scheme" to 2,
                "opt_traditional" to true,
                "network.proxy_mode" to "none",
                "fuzzy_rules" to 5
            ),
            preferences.values
        )
    }
}

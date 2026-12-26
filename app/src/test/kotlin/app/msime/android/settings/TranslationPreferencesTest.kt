package app.msime.android.settings

import app.msime.android.services.translation.TranslationPreferences
import app.msime.android.services.translation.translationPreferences
import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Test

class TranslationPreferencesTest {
    private val store = SettingsStore(FakeContext())

    @Test
    fun everythingThatGoesOnlineStartsSwitchedOff() {
        val preferences = store.translationPreferences()
        assertEquals(TranslationPreferences(), preferences)
        assertEquals("none", preferences.chineseProvider)
        assertEquals("none", preferences.englishProvider)
        assertEquals(false, preferences.chineseOn || preferences.englishOn)
        assertEquals("en" to "zh", preferences.chineseTarget to preferences.englishTarget)
        assertEquals(true, preferences.chineseShowPos && preferences.englishShowPos)
        assertEquals("ap-guangzhou", preferences.tencentRegion)
    }

    @Test
    fun storedValuesAreReadAndUnknownChoicesFallBack() {
        store.setBool("general.candidate_translations", true)
        store.setString("translation.provider", "tencent")
        store.setString("translation.english_provider", "bogus")
        store.setString("tencent_tmt.target_language", "ja")
        store.setString("translation.english_target_language", "en")
        val preferences = store.translationPreferences()
        assertEquals(true, preferences.chineseOn)
        assertEquals("tencent", preferences.chineseProvider)
        assertEquals("none", preferences.englishProvider)
        assertEquals("ja", preferences.chineseTarget)
        assertEquals("zh", preferences.englishTarget)
    }
}

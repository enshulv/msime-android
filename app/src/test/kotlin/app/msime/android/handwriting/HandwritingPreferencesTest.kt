package app.msime.android.handwriting

import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class HandwritingPreferencesTest {
    private val store = SettingsStore(FakeContext())
    private val preferences = HandwritingPreferences(store)

    @Test
    fun handwritingIsOffAndSimplifiedUntilChanged() {
        assertFalse(preferences.enabled)
        assertEquals(HandwritingLanguage.SIMPLIFIED, preferences.language)
        assertEquals(4, preferences.strokeWidthDp)
    }

    @Test
    fun aStoredTraditionalChoiceReadsAsSimplified() {
        store.setString(SettingKeys.AndroidHandwritingLanguage.MIGRATED_FROM, "zh-Hant")
        assertEquals(HandwritingLanguage.SIMPLIFIED, preferences.language)
    }

    @Test
    fun storedValuesAreReadBackWithinTheirRange() {
        store.setString(SettingKeys.AndroidHandwritingLanguage.STORAGE, "en")
        store.setInt(SettingKeys.AndroidHandwritingStrokeWidth.STORAGE, 99)
        assertEquals(HandwritingLanguage.ENGLISH, preferences.language)
        assertEquals(12, preferences.strokeWidthDp)
        store.setString(SettingKeys.AndroidHandwritingLanguage.STORAGE, "fr")
        store.setInt(SettingKeys.AndroidHandwritingStrokeWidth.STORAGE, 1)
        assertEquals(HandwritingLanguage.SIMPLIFIED, preferences.language)
        assertEquals(2, preferences.strokeWidthDp)
    }
}

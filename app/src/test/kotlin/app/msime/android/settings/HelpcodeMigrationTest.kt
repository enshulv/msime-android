package app.msime.android.settings

import app.msime.android.testing.FakePreferences
import org.junit.Assert.assertEquals
import org.junit.Test

class HelpcodeMigrationTest {
    private val prefs = FakePreferences()
    private val old = SettingKeys.AndroidHelpcodeScheme.STORAGE

    private fun published() = prefs.values - old

    @Test
    fun aFreshInstallKeepsTheDefaults() {
        migrateHelpcodeSettings(prefs)
        assertEquals(emptyMap<String, Any>(), prefs.values)
    }

    @Test
    fun anOffSchemeKeepsTheDefaults() {
        prefs.values[old] = 0
        migrateHelpcodeSettings(prefs)
        assertEquals(emptyMap<String, Any>(), published())
    }

    @Test
    fun aChosenSchemeTurnsBothOnWithUppercaseOnlyForShuangpin() {
        prefs.values[old] = 3
        migrateHelpcodeSettings(prefs)
        assertEquals(
            mapOf<String, Any>(
                "helpcode.quanpin_helpcode" to true,
                "helpcode.quanpin_helpcode_schema" to "lantian",
                "helpcode.shuangpin_helpcode" to true,
                "helpcode.shuangpin_helpcode_schema" to "lantian",
                "helpcode.shuangpin_helpcode_direct" to false,
                "helpcode.shuangpin_helpcode_trigger_semicolon" to false,
                "helpcode.shuangpin_helpcode_trigger_uppercase" to true
            ),
            published()
        )
    }

    @Test
    fun choicesMadeAfterTheMigrationSurviveTheNextStart() {
        prefs.values[old] = 1
        migrateHelpcodeSettings(prefs)
        prefs.values["helpcode.quanpin_helpcode"] = false
        migrateHelpcodeSettings(prefs)
        assertEquals(false, prefs.values["helpcode.quanpin_helpcode"])
    }

    @Test
    fun theOldRowNeverOverwritesNewSettingsAlreadyThere() {
        prefs.values[old] = 1
        migrateHelpcodeSettings(prefs)
        val kept = published()
        prefs.values[old] = 0
        migrateHelpcodeSettings(prefs)
        prefs.values[old] = 2
        migrateHelpcodeSettings(prefs)
        assertEquals(kept, published())
    }

    @Test
    fun switchesRemovedByRestoringAnOlderBackupAreWrittenAgain() {
        prefs.values[old] = 3
        migrateHelpcodeSettings(prefs)
        prefs.values.keys.removeAll { it.startsWith("helpcode.") }

        migrateHelpcodeSettings(prefs)

        assertEquals("lantian", prefs.values["helpcode.shuangpin_helpcode_schema"])
    }

    @Test
    fun anUnknownStoredNumberIsIgnored() {
        prefs.values[old] = 99
        migrateHelpcodeSettings(prefs)
        assertEquals(emptyMap<String, Any>(), published())
    }
}

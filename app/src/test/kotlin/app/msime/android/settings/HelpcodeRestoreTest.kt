package app.msime.android.settings

import android.app.Application
import android.content.Context
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class HelpcodeRestoreTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val store = SettingsStore(context)
    private val prefs = store.raw()

    @Before
    fun setUp() {
        prefs.edit().clear().commit()
    }

    private fun upgradedPhoneWithChangedHelpcodes(): String {
        prefs.edit().putInt(SettingKeys.AndroidHelpcodeScheme.STORAGE, 3).commit()
        migrateHelpcodeSettings(prefs)
        prefs.edit()
            .putBoolean(SettingKeys.HelpcodeQuanpinHelpcode.STORAGE, false)
            .putString(SettingKeys.HelpcodeShuangpinHelpcodeSchema.STORAGE, "xiaohe")
            .putBoolean(SettingKeys.HelpcodeShuangpinHelpcodeTriggerSemicolon.STORAGE, true)
            .commit()
        return SettingsTransfer(store, { it() }).export()
    }

    private fun chosen() = listOf(
        prefs.all[SettingKeys.HelpcodeQuanpinHelpcode.STORAGE],
        prefs.all[SettingKeys.HelpcodeShuangpinHelpcodeSchema.STORAGE],
        prefs.all[SettingKeys.HelpcodeShuangpinHelpcodeTriggerSemicolon.STORAGE]
    )

    private val changed = listOf<Any?>(false, "xiaohe", true)

    @Test
    fun aBackupRestoredOnANewPhoneKeepsTheHelpcodeChoices() {
        val backup = upgradedPhoneWithChangedHelpcodes()
        prefs.edit().clear().commit()

        SettingsTransfer(store, { it() }).restore(backup)
        migrateHelpcodeSettings(prefs)

        assertEquals(changed, chosen())
    }

    @Test
    fun aBackupNamingTablesNoLongerShippedRestoresWithTheOtherChoices() {
        upgradedPhoneWithChangedHelpcodes()
        prefs.edit()
            .putString(SettingKeys.HelpcodeQuanpinHelpcodeSchema.STORAGE, "jiajia")
            .putString(SettingKeys.HelpcodeShuangpinHelpcodeSchema.STORAGE, "shouyouplus")
            .commit()
        val backup = SettingsTransfer(store, { it() }).export()
        prefs.edit().clear().commit()

        SettingsTransfer(store, { it() }).restore(backup)
        migrateHelpcodeSettings(prefs)

        assertEquals(listOf<Any?>(false, "shouyouplus", true), chosen())
        assertEquals("jiajia", prefs.all[SettingKeys.HelpcodeQuanpinHelpcodeSchema.STORAGE])
    }

    private fun effective() = listOf<Any?>(
        prefs.getBoolean(
            SettingKeys.HelpcodeQuanpinHelpcode.STORAGE,
            SettingKeys.HelpcodeQuanpinHelpcode.DEFAULT
        ),
        prefs.getBoolean(
            SettingKeys.HelpcodeShuangpinHelpcode.STORAGE,
            SettingKeys.HelpcodeShuangpinHelpcode.DEFAULT
        )
    )

    private fun syncedToANewPhone(backup: String) {
        prefs.edit().clear().commit()
        SettingsTransfer(store, { it() }).adopt(backup)
        migrateHelpcodeSettings(prefs)
    }

    @Test
    fun settingsSyncedToAnotherPhoneKeepTheHelpcodeChoices() {
        syncedToANewPhone(upgradedPhoneWithChangedHelpcodes())

        assertEquals(listOf<Any?>(false, true), effective())
        assertEquals("xiaohe", prefs.all[SettingKeys.HelpcodeShuangpinHelpcodeSchema.STORAGE])
    }

    @Test
    fun helpcodesTurnedBackOffStayOffOnAnotherPhone() {
        prefs.edit().putInt(SettingKeys.AndroidHelpcodeScheme.STORAGE, 3).commit()
        migrateHelpcodeSettings(prefs)
        prefs.edit()
            .putBoolean(SettingKeys.HelpcodeQuanpinHelpcode.STORAGE, false)
            .putBoolean(SettingKeys.HelpcodeShuangpinHelpcode.STORAGE, false)
            .putString(
                SettingKeys.HelpcodeQuanpinHelpcodeSchema.STORAGE,
                SettingKeys.HelpcodeQuanpinHelpcodeSchema.DEFAULT
            )
            .putString(
                SettingKeys.HelpcodeShuangpinHelpcodeSchema.STORAGE,
                SettingKeys.HelpcodeShuangpinHelpcodeSchema.DEFAULT
            )
            .putBoolean(
                SettingKeys.HelpcodeShuangpinHelpcodeDirect.STORAGE,
                SettingKeys.HelpcodeShuangpinHelpcodeDirect.DEFAULT
            )
            .putBoolean(
                SettingKeys.HelpcodeShuangpinHelpcodeTriggerSemicolon.STORAGE,
                SettingKeys.HelpcodeShuangpinHelpcodeTriggerSemicolon.DEFAULT
            )
            .putBoolean(
                SettingKeys.HelpcodeShuangpinHelpcodeTriggerUppercase.STORAGE,
                SettingKeys.HelpcodeShuangpinHelpcodeTriggerUppercase.DEFAULT
            )
            .commit()

        syncedToANewPhone(SettingsTransfer(store, { it() }).export())

        assertEquals(listOf<Any?>(false, false), effective())
    }

    @Test
    fun aSettingsFileCarryingOnlyTheOldRowDoesNotBringItOver() {
        prefs.edit().putInt(SettingKeys.AndroidHelpcodeScheme.STORAGE, 3).commit()
        val file = JSONObject(SettingsTransfer(store, { it() }).export())
        file.keys().asSequence().filter { it.startsWith("helpcode.") }.toList().forEach { file.remove(it) }

        syncedToANewPhone(file.toString())

        assertEquals(listOf<Any?>(false, false), effective())
    }

    @Test
    fun aChoiceNotYetMigratedStillReachesAnotherPhone() {
        prefs.edit().putInt(SettingKeys.AndroidHelpcodeScheme.STORAGE, 3).commit()
        (context as Application).onCreate()

        syncedToANewPhone(SettingsTransfer(store, { it() }).export())

        assertEquals(listOf<Any?>(true, true), effective())
    }

    @Test
    fun aBackupRestoredOnAPhoneThatUpgradedFromAnotherSchemeKeepsItsChoices() {
        val backup = upgradedPhoneWithChangedHelpcodes()
        prefs.edit().clear().commit()
        prefs.edit().putInt(SettingKeys.AndroidHelpcodeScheme.STORAGE, 1).commit()
        migrateHelpcodeSettings(prefs)

        SettingsTransfer(store, { it() }).restore(backup)
        migrateHelpcodeSettings(prefs)

        assertEquals(changed, chosen())
    }
}

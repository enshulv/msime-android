package app.msime.android.service

import app.msime.android.core.MsimeEngine
import app.msime.android.keyboard.KeyAction
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpgradedSettingsServiceTest {
    private fun startTheProcess() = RuntimeEnvironment.getApplication().onCreate()

    @Test
    fun aHelpcodeRowChangedInTheSettingsBeforeTheKeyboardKeepsTheOldScheme() {
        settingsPreferences().edit().putInt(SettingKeys.AndroidHelpcodeScheme.STORAGE, 2).commit()
        startTheProcess()
        val settings = SettingsStore(RuntimeEnvironment.getApplication())
        settings.setBool(SettingKeys.HelpcodeShuangpinHelpcodeTriggerUppercase.STORAGE, false)

        ServiceHarness()

        val stored = settingsPreferences().all
        assertEquals(true, stored[SettingKeys.HelpcodeQuanpinHelpcode.STORAGE])
        assertEquals("xiaohe", stored[SettingKeys.HelpcodeShuangpinHelpcodeSchema.STORAGE])
        assertEquals(false, stored[SettingKeys.HelpcodeShuangpinHelpcodeTriggerUppercase.STORAGE])
    }

    @Test
    fun englishChosenAfterJapaneseWasAdoptedSurvivesTheNextKeyboard() {
        assertEquals(
            MsimeEngine.MODE_JAPANESE,
            modeAfterStarting(japanese = true, english = true, throughMain = false)
        )
        settingsPreferences().edit().putBoolean("english_mode", true).commit()

        assertEquals(MsimeEngine.MODE_ENGLISH, ServiceHarness().languageMode)
    }

    @Test
    fun aSemicolonAfterASyllableIsStillASemicolonWithTheOldHelpcodeSchemeChosen() {
        settingsPreferences().edit()
            .putInt("chinese_scheme", 1)
            .putInt("shuangpin_scheme", 0)
            .putInt(SettingKeys.AndroidHelpcodeScheme.STORAGE, 1)
            .commit()
        startTheProcess()
        val keyboard = ServiceHarness()
        keyboard.type("ni")
        val first = keyboard.engine.candidates().first().text

        keyboard.press(KeyAction.Punctuation(';'))

        assertEquals("$first；", keyboard.committed.joinToString(""))
        assertEquals("", keyboard.engine.raw())
    }

    private fun modeAfterStarting(japanese: Boolean, english: Boolean, throughMain: Boolean): Int {
        val editor = settingsPreferences().edit()
            .putBoolean("japanese_mode", japanese)
            .putBoolean("english_mode", english)
        if (throughMain) editor.putBoolean("language_choice_adopted", true)
        editor.commit()
        return ServiceHarness().languageMode
    }

    @Test
    fun aUserLeftInJapaneseStartsInJapanese() =
        assertEquals(MsimeEngine.MODE_JAPANESE, modeAfterStarting(japanese = true, english = true, throughMain = false))

    @Test
    fun aUserLeftInEnglishStartsInEnglish() =
        assertEquals(MsimeEngine.MODE_ENGLISH, modeAfterStarting(japanese = false, english = true, throughMain = false))

    @Test
    fun aUserLeftInChineseStartsInChinese() = assertEquals(
        MsimeEngine.MODE_CHINESE,
        modeAfterStarting(japanese = false, english = false, throughMain = false)
    )

    @Test
    fun anEnglishDefaultWithNoStoredChoiceIsNotOverriddenForJapanese() {
        settingsPreferences().edit()
            .putBoolean("japanese_mode", true)
            .putString(SettingKeys.InputDefaultImeMode.STORAGE, "english")
            .commit()

        assertEquals(MsimeEngine.MODE_ENGLISH, ServiceHarness().languageMode)
    }

    @Test
    fun englishChosenAfterTheLanguagesWereAdoptedStays() =
        assertEquals(MsimeEngine.MODE_ENGLISH, modeAfterStarting(japanese = true, english = true, throughMain = true))
}

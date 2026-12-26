/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.core.MsimeEngine
import app.msime.android.data.AppModeRepository
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import app.msime.android.testing.permit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageStateTest {
    private val context = FakeContext()
    private val settings = SettingsStore(context)
    private val languages = LanguageState(settings)

    private fun savedEnglish() = settings.getBool(SettingsStore.K_ENGLISH_MODE, false)

    @Test
    fun aPasswordFieldStartsInDirectEnglish() {
        languages.enter(password = true, restarting = false, permit = null)
        assertEquals(MsimeEngine.MODE_ENGLISH, languages.mode)
        assertTrue(languages.direct)
    }

    @Test
    fun switchingInsideAPasswordFieldLeavesTheSavedLanguageAlone() {
        languages.enter(password = true, restarting = false, permit = null)
        assertEquals(MsimeEngine.MODE_CHINESE, languages.toggle())
        assertFalse(languages.direct)
        assertFalse(savedEnglish())
        assertEquals(MsimeEngine.MODE_ENGLISH, languages.toggle())
        assertTrue(languages.direct)
        assertFalse(savedEnglish())
    }

    @Test
    fun theChoiceLastsAsLongAsTheSamePasswordField() {
        languages.enter(password = true, restarting = false, permit = null)
        languages.toggle()
        languages.enter(password = true, restarting = true, permit = null)
        assertEquals(MsimeEngine.MODE_CHINESE, languages.refresh())
        languages.enter(password = true, restarting = false, permit = null)
        assertEquals(MsimeEngine.MODE_ENGLISH, languages.mode)
    }

    @Test
    fun leavingAPasswordFieldRestoresTheSavedLanguage() {
        languages.enter(password = true, restarting = false, permit = null)
        languages.enter(password = false, restarting = false, permit = permit)
        assertEquals(MsimeEngine.MODE_CHINESE, languages.mode)
        assertFalse(languages.direct)
        settings.setBool("japanese_mode", true)
        assertEquals(MsimeEngine.MODE_JAPANESE, languages.refresh())
    }

    @Test
    fun switchingInAnOrdinaryFieldIsRemembered() {
        languages.enter(password = false, restarting = false, permit = permit)
        assertEquals(MsimeEngine.MODE_ENGLISH, languages.toggle())
        assertTrue(savedEnglish())
        assertFalse(languages.direct)
        assertEquals(MsimeEngine.MODE_ENGLISH, languages.refresh())
    }

    private val folder = java.nio.file.Files.createTempDirectory("modes").toFile()
    private val apps = AppModeRepository(java.io.File(folder, "app-modes"))
    private val perApp = LanguageState(settings, apps)

    private fun choose(key: String, value: String) = settings.setString(key, value)

    private fun LanguageState.open(app: String?, password: Boolean = false) =
        enter(password = password, restarting = false, permit.takeUnless { password }, app)

    @Test
    fun eachApplicationKeepsItsOwnLanguage() {
        choose("input.ime_mode_scope", "app")
        perApp.open("a")
        perApp.toggle()
        perApp.open("b")
        assertEquals(MsimeEngine.MODE_CHINESE, perApp.mode)
        perApp.open("a")
        assertEquals(MsimeEngine.MODE_ENGLISH, perApp.mode)
        assertFalse(savedEnglish())
    }

    @Test
    fun oneLanguageIsSharedUnderTheGlobalScope() {
        perApp.open("a")
        perApp.toggle()
        perApp.open("b")
        assertEquals(MsimeEngine.MODE_ENGLISH, perApp.mode)
        assertFalse(java.io.File(folder, "app-modes").exists())
        assertEquals(null, apps.english("a"))
    }

    @Test
    fun anUnknownPackageNameFallsBackToTheGlobalLanguage() {
        choose("input.ime_mode_scope", "app")
        perApp.open(null)
        perApp.toggle()
        assertTrue(savedEnglish())
        perApp.open("")
        assertEquals(MsimeEngine.MODE_ENGLISH, perApp.mode)
    }

    @Test
    fun aNewApplicationStartsInTheDefaultLanguage() {
        choose("input.ime_mode_scope", "app")
        choose("input.default_ime_mode", "english")
        perApp.open("a")
        assertEquals(MsimeEngine.MODE_ENGLISH, perApp.mode)
        perApp.toggle()
        perApp.open("a")
        assertEquals(MsimeEngine.MODE_CHINESE, perApp.mode)
    }

    @Test
    fun theDefaultLanguageAppliesOnFirstUseUnderTheGlobalScope() {
        choose("input.default_ime_mode", "english")
        perApp.open("a")
        assertEquals(MsimeEngine.MODE_ENGLISH, perApp.mode)
        perApp.toggle()
        perApp.open("b")
        assertEquals(MsimeEngine.MODE_CHINESE, perApp.mode)
    }

    @Test
    fun thePasswordFieldNeverWritesAnApplicationRecord() {
        choose("input.ime_mode_scope", "app")
        perApp.open("a", password = true)
        assertEquals(MsimeEngine.MODE_ENGLISH, perApp.mode)
        perApp.toggle()
        perApp.toEnglish()
        assertEquals(null, apps.english("a"))
        perApp.open("a")
        assertEquals(MsimeEngine.MODE_CHINESE, perApp.mode)
    }

    @Test
    fun japaneseIsTheNativeLanguageAndSwitchesWithEnglish() {
        settings.setBool("japanese_mode", true)
        perApp.open("a")
        assertEquals(MsimeEngine.MODE_JAPANESE, perApp.mode)
        assertEquals(MsimeEngine.MODE_ENGLISH, perApp.toggle())
        assertEquals(MsimeEngine.MODE_ENGLISH, perApp.refresh())
        assertEquals(MsimeEngine.MODE_JAPANESE, perApp.toggle())
        assertEquals(MsimeEngine.MODE_JAPANESE, perApp.refresh())
    }

    @Test
    fun theChineseJapaneseTargetGoesBackToChineseFromEnglishFirst() {
        choose("keybindings.language_switch_target", "chinese_japanese")
        perApp.open("a")
        assertEquals(MsimeEngine.MODE_JAPANESE, perApp.toggle())
        assertEquals(MsimeEngine.MODE_CHINESE, perApp.toggle())
        settings.setBool("japanese_mode", true)
        perApp.toEnglish()
        assertEquals(MsimeEngine.MODE_CHINESE, perApp.toggle())
        assertEquals(MsimeEngine.MODE_CHINESE, perApp.refresh())
    }

    @Test
    fun theJapaneseShortcutSwitchesBetweenChineseAndJapanese() {
        perApp.open("a")
        perApp.toEnglish()
        assertEquals(MsimeEngine.MODE_JAPANESE, perApp.toggleJapanese())
        assertEquals(MsimeEngine.MODE_CHINESE, perApp.toggleJapanese())
        perApp.open("a", password = true)
        assertEquals(MsimeEngine.MODE_ENGLISH, perApp.toggleJapanese())
        assertFalse(settings.getBool("japanese_mode", false))
    }

    @Test
    fun englishChosenByEscapeBelongsToTheApplication() {
        choose("input.ime_mode_scope", "app")
        perApp.open("vim")
        assertEquals(MsimeEngine.MODE_ENGLISH, perApp.toEnglish())
        perApp.open("chat")
        assertEquals(MsimeEngine.MODE_CHINESE, perApp.mode)
        perApp.open("vim")
        assertEquals(MsimeEngine.MODE_ENGLISH, perApp.mode)
    }

    @Test
    fun choosingALanguageRemembersItAndKeepsTheDefaultOne() {
        languages.enter(password = false, restarting = false, permit = permit)

        assertEquals(MsimeEngine.MODE_JAPANESE, languages.choose(MsimeEngine.MODE_JAPANESE))
        assertEquals(MsimeEngine.MODE_ENGLISH, languages.choose(MsimeEngine.MODE_ENGLISH))
        assertTrue(savedEnglish())
        assertEquals(MsimeEngine.MODE_JAPANESE, languages.toggle())
        assertEquals(MsimeEngine.MODE_CHINESE, languages.choose(MsimeEngine.MODE_CHINESE))
        assertFalse(savedEnglish())
        assertFalse(settings.getBool("japanese_mode", false))
    }

    @Test
    fun aPasswordFieldNeverTurnsJapanese() {
        languages.enter(password = true, restarting = false, permit = null)

        assertEquals(MsimeEngine.MODE_ENGLISH, languages.choose(MsimeEngine.MODE_JAPANESE))
        assertEquals(MsimeEngine.MODE_CHINESE, languages.choose(MsimeEngine.MODE_CHINESE))
        assertFalse(settings.getBool("japanese_mode", false))
    }

    @Test
    fun theEnglishCandidateShortcutSwitchesBetweenChineseAndEnglishOnly() {
        settings.setString(SettingKeys.KeybindingsLanguageSwitchTarget.STORAGE, "chinese_japanese")
        languages.enter(password = false, restarting = false, permit = permit)

        assertEquals(MsimeEngine.MODE_ENGLISH, languages.toggleEnglishCandidates())
        assertTrue(savedEnglish())
        assertEquals(MsimeEngine.MODE_CHINESE, languages.toggleEnglishCandidates())
        assertFalse(savedEnglish())
    }

    @Test
    fun theEnglishCandidateShortcutLeavesJapaneseAndPasswordFieldsAlone() {
        languages.enter(password = false, restarting = false, permit = permit)
        languages.toggleJapanese()

        assertNull(languages.toggleEnglishCandidates())
        assertEquals(MsimeEngine.MODE_JAPANESE, languages.mode)

        languages.enter(password = true, restarting = false, permit = null)

        assertNull(languages.toggleEnglishCandidates())
        assertEquals(MsimeEngine.MODE_ENGLISH, languages.mode)
    }
}

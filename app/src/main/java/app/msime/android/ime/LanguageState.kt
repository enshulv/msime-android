/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.core.MsimeEngine
import app.msime.android.data.AppModeRepository
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore

fun modeName(mode: Int): String = when (mode) {
    MsimeEngine.MODE_CHINESE -> "中文输入"
    MsimeEngine.MODE_JAPANESE -> "日语输入"
    else -> "英文输入"
}

fun languageLabel(mode: Int): String = when (mode) {
    MsimeEngine.MODE_CHINESE -> "拼音"
    MsimeEngine.MODE_JAPANESE -> "日语"
    else -> "English"
}

class LanguageState(private val settings: SettingsStore, private val apps: AppModeRepository? = null) {
    var mode = MsimeEngine.MODE_CHINESE
        private set
    private var password = false
    private var unrecorded = false
    private var chosenHere: Int? = null
    private var app: String? = null

    val direct: Boolean
        get() = password && mode == MsimeEngine.MODE_ENGLISH

    fun adoptLegacyChoice() {
        if (settings.getBool(K_LEGACY_ADOPTED, false)) return
        if (native() == MsimeEngine.MODE_JAPANESE) settings.setBool(SettingsStore.K_ENGLISH_MODE, false)
        settings.setBool(K_LEGACY_ADOPTED, true)
    }

    fun enter(password: Boolean, restarting: Boolean, app: String? = null, sensitive: Boolean = false) {
        val unrecorded = password || sensitive
        if (!(restarting && unrecorded && this.unrecorded && password == this.password)) chosenHere = null
        this.password = password
        this.unrecorded = unrecorded
        this.app = app?.takeIf { it.isNotEmpty() }
        refresh()
    }

    fun refresh(): Int {
        mode = chosenHere ?: if (password) MsimeEngine.MODE_ENGLISH else saved()
        return mode
    }

    fun toggle(): Int {
        if (!password && switchesToJapanese()) return chooseNative(japanese = mode == MsimeEngine.MODE_CHINESE)
        return chooseEnglish(mode != MsimeEngine.MODE_ENGLISH)
    }

    fun toEnglish(): Int = chooseEnglish(true)

    val offersEnglishCandidates: Boolean
        get() = !password && mode != MsimeEngine.MODE_JAPANESE

    fun toggleEnglishCandidates(): Int? {
        if (!offersEnglishCandidates) return null
        return chooseEnglish(mode != MsimeEngine.MODE_ENGLISH)
    }

    fun toggleJapanese(): Int {
        if (password) return mode
        return chooseNative(japanese = mode != MsimeEngine.MODE_JAPANESE)
    }

    private fun chooseEnglish(english: Boolean): Int {
        mode = if (english) MsimeEngine.MODE_ENGLISH else native()
        if (password) {
            chosenHere = mode
            return mode
        }
        val recorded = recordedApp()
        if (recorded != null && unrecorded) {
            chosenHere = mode
        } else if (recorded == null) {
            settings.setBool(SettingsStore.K_ENGLISH_MODE, english)
        } else {
            apps?.remember(recorded, english)
        }
        return mode
    }

    private fun chooseNative(japanese: Boolean): Int {
        settings.setBool(SettingKeys.InputMode.STORAGE, japanese)
        return chooseEnglish(false)
    }

    private fun switchesToJapanese(): Boolean = SettingKeys.KeybindingsLanguageSwitchTarget.read(
        settings.getString(
            SettingKeys.KeybindingsLanguageSwitchTarget.STORAGE,
            SettingKeys.KeybindingsLanguageSwitchTarget.DEFAULT
        )
    ) == TARGET_CHINESE_JAPANESE

    private fun recordedApp(): String? {
        val scope = SettingKeys.InputImeModeScope.read(
            settings.getString(SettingKeys.InputImeModeScope.STORAGE, SettingKeys.InputImeModeScope.DEFAULT)
        )
        return app.takeIf { scope == SCOPE_APP && apps != null }
    }

    private fun defaultEnglish(): Boolean = SettingKeys.InputDefaultImeMode.read(
        settings.getString(SettingKeys.InputDefaultImeMode.STORAGE, SettingKeys.InputDefaultImeMode.DEFAULT)
    ) == DEFAULT_ENGLISH

    private fun native(): Int = if (settings.getBool(SettingKeys.InputMode.STORAGE, SettingKeys.InputMode.DEFAULT)) {
        MsimeEngine.MODE_JAPANESE
    } else {
        MsimeEngine.MODE_CHINESE
    }

    private fun saved(): Int {
        val recorded = recordedApp()
        val english = if (recorded == null) {
            settings.getBool(SettingsStore.K_ENGLISH_MODE, defaultEnglish())
        } else {
            apps?.english(recorded) ?: defaultEnglish()
        }
        return if (english) MsimeEngine.MODE_ENGLISH else native()
    }

    private companion object {
        const val K_LEGACY_ADOPTED = "language_choice_adopted"
        const val SCOPE_APP = "app"
        const val DEFAULT_ENGLISH = "english"
        const val TARGET_CHINESE_JAPANESE = "chinese_japanese"
    }
}

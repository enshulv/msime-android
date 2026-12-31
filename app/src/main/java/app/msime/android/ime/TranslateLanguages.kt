/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.choose

const val AUTO = "auto"
private const val CHINESE = "zh"
private const val ENGLISH = "en"

class TranslateLanguages(private val settings: SettingsStore) {
    val original: String get() = settings.choose(SettingKeys.AndroidTranslateBoxSource)
    val target: String get() = settings.choose(SettingKeys.AndroidTranslateBoxTarget)

    fun from(language: String) = speak(language, if (language == target) known(null) else target)

    fun to(language: String) = speak(if (language == original) target else original, language)

    fun swap(heard: String?) = speak(target, known(heard))

    private fun known(heard: String?): String = original.takeIf { it != AUTO }
        ?: heard?.takeIf { it != target }
        ?: if (target == CHINESE) ENGLISH else CHINESE

    private fun speak(from: String, to: String) {
        settings.setString(SettingKeys.AndroidTranslateBoxSource.STORAGE, from)
        settings.setString(SettingKeys.AndroidTranslateBoxTarget.STORAGE, to)
    }
}

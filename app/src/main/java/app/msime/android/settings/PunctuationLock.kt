/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

enum class PunctuationLock {
    FOLLOW,
    CHINESE,
    ENGLISH;

    fun chinese(chosen: Boolean): Boolean = when (this) {
        FOLLOW -> chosen
        CHINESE -> true
        ENGLISH -> false
    }

    companion object {
        fun of(settings: SettingsStore): PunctuationLock {
            val key = SettingKeys.InputPunctuationLock
            val stored = key.read(settings.getString(key.STORAGE, null))
            return entries.firstOrNull { it.name.lowercase() == stored } ?: FOLLOW
        }
    }
}

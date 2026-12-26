/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

private val HEX_COLOR = Regex("#[0-9a-fA-F]{6}")
private const val OPAQUE = 0xFF000000.toInt()

class CandidateStyleSettings(private val store: SettingsStore) {
    private fun stored(key: String): Any? = store.raw().all[key]

    fun fontSizeSp(): Int {
        val value = stored(SettingKeys.AppearanceFontSize.STORAGE) as? Int ?: SettingKeys.AppearanceFontSize.DEFAULT
        return value.coerceIn(SettingKeys.AppearanceFontSize.MIN, SettingKeys.AppearanceFontSize.MAX)
    }

    fun textColor(): Int? = color(SettingKeys.AppearanceCandTextColor.STORAGE)

    fun firstTextColor(): Int? = color(SettingKeys.AppearanceFirstCandidateTextColor.STORAGE)

    fun firstBackground(): Boolean = stored(SettingKeys.AppearanceFirstCandidateBackground.STORAGE) as? Boolean
        ?: SettingKeys.AppearanceFirstCandidateBackground.DEFAULT

    fun swipePaging(): Boolean = stored(SettingKeys.AndroidCandidateSwipePaging.STORAGE) as? Boolean
        ?: SettingKeys.AndroidCandidateSwipePaging.DEFAULT

    private fun color(key: String): Int? {
        val value = stored(key) as? String ?: return null
        return if (HEX_COLOR.matches(value)) OPAQUE or value.substring(1).toInt(16) else null
    }
}

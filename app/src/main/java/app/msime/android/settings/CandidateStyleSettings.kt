/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

private val HEX_COLOR = Regex("#[0-9a-fA-F]{6}")
private const val OPAQUE = 0xFF000000.toInt()

class CandidateStyleSettings(private val store: SettingsStore) {
    fun fontSizeSp(): Int {
        val value = store.read(SettingKeys.AppearanceFontSize)
        return value.coerceIn(SettingKeys.AppearanceFontSize.MIN, SettingKeys.AppearanceFontSize.MAX)
    }

    fun textColor(): Int? = color(SettingKeys.AppearanceCandTextColor.STORAGE)

    fun firstTextColor(): Int? = color(SettingKeys.AppearanceFirstCandidateTextColor.STORAGE)

    fun firstBackground(): Boolean = store.read(SettingKeys.AppearanceFirstCandidateBackground)

    fun swipePaging(): Boolean = store.read(SettingKeys.AndroidCandidateSwipePaging)

    private fun color(key: String): Int? {
        val value = store.getString(key, null) ?: return null
        return if (HEX_COLOR.matches(value)) OPAQUE or value.substring(1).toInt(16) else null
    }
}

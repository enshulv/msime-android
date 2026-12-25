package app.msime.android.handwriting

import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore

class HandwritingPreferences(private val store: SettingsStore) {
    val enabled: Boolean
        get() = store.getBool(
            SettingKeys.AndroidHandwritingEnabled.STORAGE,
            SettingKeys.AndroidHandwritingEnabled.DEFAULT
        )

    val language: HandwritingLanguage
        get() = HandwritingLanguage.of(
            store.getString(
                SettingKeys.AndroidHandwritingLanguage.STORAGE,
                SettingKeys.AndroidHandwritingLanguage.DEFAULT
            ) ?: SettingKeys.AndroidHandwritingLanguage.DEFAULT
        )

    val strokeWidthDp: Int
        get() = store.getInt(
            SettingKeys.AndroidHandwritingStrokeWidth.STORAGE,
            SettingKeys.AndroidHandwritingStrokeWidth.DEFAULT
        ).coerceIn(SettingKeys.AndroidHandwritingStrokeWidth.MIN, SettingKeys.AndroidHandwritingStrokeWidth.MAX)
}

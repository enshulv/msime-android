package app.msime.android.handwriting

import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.choose
import app.msime.android.settings.read

class HandwritingPreferences(private val store: SettingsStore) {
    val enabled: Boolean
        get() = store.read(SettingKeys.AndroidHandwritingEnabled)

    val language: HandwritingLanguage
        get() = HandwritingLanguage.of(
            store.choose(SettingKeys.AndroidHandwritingLanguage)
        )

    val strokeWidthDp: Int
        get() = store.read(
            SettingKeys.AndroidHandwritingStrokeWidth
        ).coerceIn(SettingKeys.AndroidHandwritingStrokeWidth.MIN, SettingKeys.AndroidHandwritingStrokeWidth.MAX)
}

package app.msime.android.upgrade

import app.msime.android.settings.SettingKeys
import org.json.JSONObject

private const val DEVICE_PREFIX = "platform.android."
private const val INCOGNITO = "platform.android.incognito"

private const val SWIPE_DIRECTION = "platform.android.swipe_symbols_direction"
private val SCHEMES = setOf("quanpin", "shuangpin", "wubi", "zhuyin")

private class Source {
    val preferences = JSONObject()
    val device = JSONObject()
    val feedback = JSONObject()
    val keys = HashSet<String>()

    fun preference(name: String, value: Any, vararg targets: String) {
        preferences.put(name, value)
        keys += targets
    }

    fun feedback(name: String, value: Any, target: String) {
        feedback.put(name, value)
        keys += target
    }
}

internal class BackupSettings(val preferences: JSONObject, val translated: LegacySettings)

internal fun readBackupSettings(settings: JSONObject, local: JSONObject, swipeWasDown: Boolean): BackupSettings {
    val source = Source()
    for (name in settings.keys()) {
        if (name.startsWith(DEVICE_PREFIX)) source.device.put(name, settings.get(name))
    }
    for (name in local.keys()) source.device.put(name, local.get(name))
    for (name in settings.keys()) source.input(name, settings.get(name))
    for (name in source.device.keys()) source.android(name, source.device.get(name))
    if (swipeWasDown && !source.device.has(SWIPE_DIRECTION)) source.device.put(SWIPE_DIRECTION, "down")
    val translated = translateSettings(source.preferences, source.device, source.feedback)
    val privacyKnown = settings.has("input.learning") || source.device.opt(INCOGNITO) == true
    return BackupSettings(
        source.preferences,
        LegacySettings(
            translated.values.filterKeys { it in source.keys },
            translated.privacy.filterKeys { it == SettingKeys.AndroidLearning.STORAGE && privacyKnown },
            translated.unsupported
        )
    )
}

private fun Source.input(name: String, value: Any) {
    when (name) {
        SettingKeys.InputSchema.KEY -> preference("scheme", value, *schemeTargets(value))

        SettingKeys.InputShuangpinSchema.KEY ->
            preference("shuangpin_profile", value, SettingKeys.InputShuangpinSchema.STORAGE)

        SettingKeys.InputWubiSchema.KEY -> preference("wubi_profile", value, SettingKeys.InputWubiSchema.STORAGE)

        "input.learning" -> preference("learning", value)

        "input.frequency_mode" -> frequency(
            "mode",
            value,
            SettingKeys.FrequencyAdjustmentMode.STORAGE,
            SettingKeys.FrequencyAdjustmentWubiMode.STORAGE,
            SettingKeys.FrequencyAdjustmentJapaneseMode.STORAGE
        )

        "input.frequency_trigger_count" ->
            frequency("trigger_count", value, SettingKeys.FrequencyAdjustmentTriggerCount.STORAGE)

        "input.frequency_linear_step" ->
            frequency("linear_step", value, SettingKeys.FrequencyAdjustmentLinearStep.STORAGE)

        SettingKeys.InputCharacterSet.KEY ->
            preference("traditional_chinese_output", value == "traditional", SettingKeys.InputCharacterSet.STORAGE)

        "input.chinese_punctuation" ->
            preference("chinese_punctuation", value, SettingKeys.AndroidChinesePunctuation.STORAGE)

        SettingKeys.InputSmartPunctuation.STORAGE ->
            preference("smart_punctuation", value, SettingKeys.InputSmartPunctuation.STORAGE)

        SettingKeys.InputPairedPunctuation.KEY ->
            preference("paired_punctuation", value, SettingKeys.InputPairedPunctuation.STORAGE)

        SettingKeys.InputWubiCodeHint.STORAGE ->
            preference("wubi_code_hint", value, SettingKeys.InputWubiCodeHint.STORAGE)

        "input.wubi_auto_commit_unique" ->
            preference("wubi_auto_commit_unique", value, SettingKeys.InputWubiFourCodeAutoCommit.STORAGE)

        SettingKeys.InputWubiFifthCodeTopCommit.STORAGE ->
            preference("wubi_fifth_code_top_commit", value, SettingKeys.InputWubiFifthCodeTopCommit.STORAGE)
    }
}

private fun Source.android(name: String, value: Any) {
    when (name) {
        "platform.android.theme" -> preference("theme", value, SettingKeys.AppearanceThemeMode.STORAGE)

        "platform.android.keyboard_layout" ->
            preference("touch_keyboard_layout", value, SettingKeys.AndroidKeyboardType.STORAGE)

        "platform.android.sound_enabled" -> feedback("soundEnabled", value, SettingKeys.AndroidSoundMode.STORAGE)

        "platform.android.haptics_enabled" ->
            feedback("hapticsEnabled", value, SettingKeys.AndroidHapticMode.STORAGE)

        "platform.android.key_popup" -> keys += SettingKeys.AndroidPopupOnKeyPress.STORAGE

        "platform.android.space_cursor" -> keys += SettingKeys.AndroidSpaceSwipeCursor.STORAGE

        "platform.android.swipe_down_symbols", "platform.android.swipe_symbols_direction" ->
            keys += SettingKeys.AndroidSwipeSymbolDirection.STORAGE

        "platform.android.one_handed" -> keys += SettingKeys.AndroidOneHanded.STORAGE
    }
}

private fun schemeTargets(value: Any): Array<String> = when (value) {
    in SCHEMES -> arrayOf(SettingKeys.InputSchema.STORAGE)
    "japanese" -> arrayOf(SettingKeys.InputMode.STORAGE)
    else -> emptyArray()
}

private fun Source.frequency(name: String, value: Any, vararg targets: String) {
    val group = preferences.optJSONObject("frequency") ?: JSONObject().also { preferences.put("frequency", it) }
    group.put(name, value)
    keys += targets
}

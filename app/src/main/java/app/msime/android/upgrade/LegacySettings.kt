package app.msime.android.upgrade

import app.msime.android.settings.AsrProvider
import app.msime.android.settings.PolishProvider
import app.msime.android.settings.SettingKeys
import java.net.URI
import org.json.JSONObject

private val SCHEMES = listOf("quanpin", "shuangpin", "wubi", "zhuyin")
internal val SHUANGPIN = listOf(
    "xiaohe", "ziranma", "shoudao", "microsoft", "sogou", "ziguang", "smart_abc", "guobiao", "jiajia"
)
private val KEYBOARDS = listOf("twenty_six_key", "nine_key", "fourteen_key", "eighteen_key")
private val WUBI_VERSIONS = listOf("wubi86", "wubi98", "wubixsj")
private val FUZZY = listOf(
    "z-zh", "c-ch", "s-sh", "n-l", "f-h", "r-l", "an-ang", "en-eng", "in-ing", "ian-iang", "uan-uang"
)
private val FREQUENCY = listOf("disabled", "pin", "halve", "linear", "promote")
private val HELPCODES = setOf("ziranma", "xiaohe", "lantian", "shouyou2_0", "shouyouplus", "jiajia")
private const val SOUND_ON = 1
private const val LOUDEST = 100
private const val RELEASED_VOLUME = 100
private const val SOUND_OFF = 2
private const val SWIPE_NONE = 0
private const val SWIPE_DOWN = 1
private const val SWIPE_UP = 2
private val RENAMED_POLISH = mapOf("kimi" to PolishProvider.MOONSHOT, "qwen" to PolishProvider.DASHSCOPE)

internal class LegacySettings(
    val values: Map<String, Any>,
    val privacy: Map<String, Boolean>,
    val unsupported: Set<Note>
)

internal val CLOSED_PRIVACY = mapOf(
    SettingKeys.UtilityClipboardHistory.STORAGE to false,
    SettingKeys.AndroidLearning.STORAGE to false
)

internal fun translateSettings(
    preferences: JSONObject,
    android: JSONObject,
    feedback: JSONObject,
    ownTranslations: Boolean = false
): LegacySettings = Translation(preferences, android, feedback, ownTranslations).translate()

private const val VOLCENGINE_HOST = "volces.com"
private val RETIRED_MODELS = mapOf(
    "doubao-seed-1.6-flash" to "doubao-seed-2-0-mini-260428",
    "doubao-seed-1.6" to "doubao-seed-2-0-lite-260428"
)

private class Translation(
    private val preferences: JSONObject,
    private val android: JSONObject,
    private val feedback: JSONObject,
    private val ownTranslations: Boolean
) {
    private val values = LinkedHashMap<String, Any>()
    private val unsupported = LinkedHashSet<Note>()

    fun translate(): LegacySettings {
        schemes()
        pinyin()
        frequencyAndMixing()
        helpcodes()
        punctuation()
        appearance()
        voice()
        network()
        candidateTranslations()
        missingFeatures()
        return LegacySettings(values, privacy(), unsupported)
    }

    private fun currentModel(voice: JSONObject) {
        if (voice.text("polish_provider", "") != "volcengine") return
        val endpoint = voice.text("polish_endpoint", "")
        if (endpoint.isNotEmpty() && !servedByVolcengine(endpoint)) return
        RETIRED_MODELS[voice.text("polish_model", "")]?.let {
            values[SettingKeys.VoiceInputPolishModel.STORAGE] = it
        }
    }

    private fun privacy(): Map<String, Boolean> {
        val incognito = android.flag("platform.android.incognito", false)
        return mapOf(
            SettingKeys.UtilityClipboardHistory.STORAGE to
                (!incognito && preferences.flag("clipboard_history", ReleasedDefaults.CLIPBOARD_HISTORY)),
            SettingKeys.AndroidLearning.STORAGE to (!incognito && preferences.flag("learning", true))
        )
    }

    private fun schemes() {
        val scheme = preferences.text("scheme", "quanpin")
        chineseScheme(scheme)
        val profile = preferences.text("shuangpin_profile", "xiaohe")
        if (profile == "custom") {
            if (customLayoutText(preferences) == null) {
                unsupported += Note(NoteKind.SHUANGPIN, "custom")
            } else {
                values[SettingKeys.AndroidShuangpinCustom.STORAGE] = CARRIED_LAYOUT_ID
            }
        } else {
            values[SettingKeys.InputShuangpinSchema.STORAGE] = SHUANGPIN.indexOf(profile).coerceAtLeast(0)
        }
        val keyboard = preferences.text("touch_keyboard_layout", "twenty_six_key")
        if (keyboard == "nine_key_shuangpin" || keyboard == "handwriting") {
            unsupported += Note(NoteKind.KEYBOARD, keyboard)
        }
        values[SettingKeys.AndroidKeyboardType.STORAGE] = KEYBOARDS.indexOf(keyboard).coerceAtLeast(0)
        values[SettingKeys.InputWubiSchema.STORAGE] =
            WUBI_VERSIONS.indexOf(preferences.text("wubi_profile", "wubi86")).coerceAtLeast(0)
        copy("wubi_code_hint", SettingKeys.InputWubiCodeHint.STORAGE, true)
        copy("wubi_auto_commit_unique", SettingKeys.InputWubiFourCodeAutoCommit.STORAGE, true)
        copy("wubi_fifth_code_top_commit", SettingKeys.InputWubiFifthCodeTopCommit.STORAGE, true)
        copy("wubi_mixed_pinyin", SettingKeys.InputWubiMixedPinyin.STORAGE, false)
        values[SettingKeys.InputWubiZMode.STORAGE] =
            if (preferences.flag("wubi_z_wildcard", false)) "wildcard" else "off"
        values[SettingKeys.InputDefaultImeMode.STORAGE] = preferences.text("default_ime_mode", "chinese")
        values[SettingKeys.InputImeModeScope.STORAGE] =
            preferences.text("ime_mode_scope", ReleasedDefaults.IME_MODE_SCOPE)
    }

    private fun chineseScheme(scheme: String) {
        var chinese = SCHEMES.indexOf(scheme)
        if (chinese < 0) {
            if (scheme == "japanese") {
                values[SettingKeys.InputMode.STORAGE] = true
            } else {
                unsupported += Note(NoteKind.SCHEME, scheme)
            }
            chinese = SCHEMES.indexOf(preferences.text("last_chinese_scheme", "quanpin")).coerceAtLeast(0)
        }
        values[SettingKeys.InputSchema.STORAGE] = chinese
    }

    private fun pinyin() {
        val fuzzy = preferences.group("fuzzy_pinyin")
        var rules = 0
        val chosen = fuzzy.optJSONArray("rules")
        if (fuzzy.flag("enabled", false) && chosen != null) {
            for (index in 0 until chosen.length()) {
                val rule = chosen.optString(index)
                val bit = FUZZY.indexOf(rule)
                if (bit < 0) unsupported += Note(NoteKind.FUZZY, rule) else rules = rules or (1 shl bit)
            }
        }
        values[SettingKeys.AndroidFuzzyRules.STORAGE] = rules
        val quanpin = preferences.group("quanpin")
        val transposition = quanpin.flag("autocorrect_transposition", true)
        val neighbor = quanpin.flag("autocorrect_neighbor", true)
        val either = transposition || neighbor
        values[SettingKeys.QuanpinAutocorrectTransposition.STORAGE] = transposition
        values[SettingKeys.QuanpinAutocorrectNeighbor.STORAGE] = neighbor
        values[SettingKeys.QuanpinAutocorrectDeletion.STORAGE] = quanpin.flag("autocorrect_missing", either)
        values[SettingKeys.QuanpinAutocorrectInsertion.STORAGE] = quanpin.flag("autocorrect_extra", either)
    }

    private fun frequencyAndMixing() {
        val frequency = preferences.group("frequency")
        val mode = FREQUENCY.indexOf(frequency.text("mode", "promote")).takeIf { it >= 0 }
            ?: FREQUENCY.indexOf("promote")
        values[SettingKeys.FrequencyAdjustmentMode.STORAGE] = mode
        values[SettingKeys.FrequencyAdjustmentWubiMode.STORAGE] = mode
        values[SettingKeys.FrequencyAdjustmentJapaneseMode.STORAGE] = mode
        values[SettingKeys.FrequencyAdjustmentTriggerCount.STORAGE] = frequency.number("trigger_count", 1, 1..10)
        values[SettingKeys.FrequencyAdjustmentLinearStep.STORAGE] = frequency.number("linear_step", 1, 1..10)
        val limit = (preferences.opt("clipboard_history_limit") as? Number)?.toInt()
        values[SettingKeys.AndroidClipboardLimit.STORAGE] =
            limit?.takeIf { it in SettingKeys.AndroidClipboardLimit.ALLOWED }
                ?: SettingKeys.AndroidClipboardLimit.DEFAULT
        copy("enter_learns_english_word", SettingKeys.InputEnterLearnsEnglishWord.STORAGE, true)
        val mixed = preferences.group("mixed_input")
        values[SettingKeys.UtilityMixedCandidates.STORAGE] = mixed.flag("enabled", true)
        values[SettingKeys.GeneralCnEnMixedInput.STORAGE] = mixed.flag("english", true)
        values[SettingKeys.GeneralCnEnMixedInputMinChars.STORAGE] = mixed.number("minimum_prefix", 5, 1..8)
        values[SettingKeys.GeneralCnEnMixedInputFirstPageCount.STORAGE] = mixed.number("first_page_count", 1, 1..3)
        values[SettingKeys.GeneralEmojiMixedInput.STORAGE] = mixed.flag("emoji", ReleasedDefaults.EMOJI_MIXED)
        values[SettingKeys.GeneralKaomojiMixedInput.STORAGE] = mixed.flag("kaomoji", ReleasedDefaults.KAOMOJI_MIXED)
        values[SettingKeys.GeneralSymbolMixedInput.STORAGE] = mixed.flag("symbols", true)
        val modes = preferences.group("local_modes")
        mapOf(
            "quick_phrase" to SettingKeys.UtilityQuickPhrase.STORAGE,
            "date_time" to SettingKeys.UtilityDateTimeMode.STORAGE,
            "emoji" to SettingKeys.UtilityEmojiMode.STORAGE,
            "kaomoji" to SettingKeys.UtilityKaomojiMode.STORAGE,
            "super_jianpin" to SettingKeys.UtilityJianpinMode.STORAGE,
            "temporary_english" to SettingKeys.UtilityYMode.STORAGE,
            "temporary_japanese" to SettingKeys.UtilityRMode.STORAGE,
            "symbol" to SettingKeys.UtilitySymbolMode.STORAGE
        ).forEach { (old, key) -> values[key] = modes.flag(old, true) }
        if (modes.flag("command", false)) values[SettingKeys.UtilityCommand.STORAGE] = true
    }

    private fun helpcodes() {
        val quanpin = preferences.group("quanpin_helpcode")
        values[SettingKeys.HelpcodeQuanpinHelpcode.STORAGE] = quanpin.flag("enabled", ReleasedDefaults.QUANPIN_HELPCODE)
        table(quanpin, ReleasedDefaults.QUANPIN_HELPCODE_TABLE, SettingKeys.HelpcodeQuanpinHelpcodeSchema.STORAGE)
        pack("helpcode_pack_quanpin", SettingKeys.HelpcodeQuanpinHelpcodeSchema.STORAGE)
        values[SettingKeys.HelpcodeShowQpHelpcodeInCandidateWindow.STORAGE] =
            quanpin.flag("show_in_candidate_window", ReleasedDefaults.QUANPIN_HELPCODE_SHOWN)
        values[SettingKeys.AndroidQuanpinHelpcodeStrict.STORAGE] = quanpin.flag("strict_filter", false)
        val shuangpin = preferences.group("shuangpin_helpcode")
        values[SettingKeys.HelpcodeShuangpinHelpcode.STORAGE] = shuangpin.flag("enabled", false)
        table(shuangpin, "lantian", SettingKeys.HelpcodeShuangpinHelpcodeSchema.STORAGE)
        pack("helpcode_pack_shuangpin", SettingKeys.HelpcodeShuangpinHelpcodeSchema.STORAGE)
        values[SettingKeys.HelpcodeShowSpHelpcodeInCandidateWindow.STORAGE] =
            shuangpin.flag("show_in_candidate_window", true)
        val modes = shuangpin.group("modes")
        listOf(
            Triple("direct", SettingKeys.HelpcodeShuangpinHelpcodeDirect.STORAGE, true),
            Triple("trigger_backtick", SettingKeys.HelpcodeShuangpinHelpcodeTriggerBacktick.STORAGE, false),
            Triple("trigger_semicolon", SettingKeys.HelpcodeShuangpinHelpcodeTriggerSemicolon.STORAGE, true),
            Triple("trigger_uppercase", SettingKeys.HelpcodeShuangpinHelpcodeTriggerUppercase.STORAGE, false),
            Triple("mid_sentence", SettingKeys.HelpcodeShuangpinMidSentenceHelpcode.STORAGE, false),
            Triple("mid_sentence_backtick", SettingKeys.HelpcodeShuangpinMidSentenceHelpcodeBacktick.STORAGE, true),
            Triple("mid_sentence_semicolon", SettingKeys.HelpcodeShuangpinMidSentenceHelpcodeSemicolon.STORAGE, false),
            Triple("mid_sentence_uppercase", SettingKeys.HelpcodeShuangpinMidSentenceHelpcodeUppercase.STORAGE, false),
            Triple("direct_helpcode", SettingKeys.HelpcodeShuangpinDirectHelpcode.STORAGE, false),
            Triple("direct_helpcode_slash", SettingKeys.HelpcodeShuangpinDirectHelpcodeSlash.STORAGE, true),
            Triple("direct_helpcode_uppercase", SettingKeys.HelpcodeShuangpinDirectHelpcodeUppercase.STORAGE, false)
        ).forEach { (old, key, default) -> values[key] = modes.flag(old, default) }
    }

    private fun table(group: JSONObject, default: String, key: String) {
        val schema = group.text("schema", default)
        if (schema in HELPCODES || schema.startsWith("custom/")) {
            values[key] = schema
        } else {
            unsupported += Note(NoteKind.HELPCODE, schema)
        }
    }

    private fun pack(name: String, key: String) {
        val id = preferences.group("plugins").text(name, "")
        if (id.isNotEmpty()) values[key] = "custom/$id"
    }

    private fun punctuation() {
        copy("chinese_punctuation", SettingKeys.AndroidChinesePunctuation.STORAGE, true)
        copy("paired_punctuation", SettingKeys.InputPairedPunctuation.STORAGE, true)
        values[SettingKeys.AndroidFullWidth.STORAGE] =
            preferences.text("character_width", "halfwidth") == "fullwidth"
        values[SettingKeys.InputPunctuationLock.STORAGE] = preferences.text("punctuation_lock", "follow")
        copy("smart_punctuation", SettingKeys.InputSmartPunctuation.STORAGE, true)
        copy("smart_punctuation_repeat", SettingKeys.InputSmartPunctuationRepeatToChinese.STORAGE, true)
        copy(
            "smart_punctuation_space_convert",
            SettingKeys.InputSmartPunctuationSpaceConvert.STORAGE,
            ReleasedDefaults.SPACE_CONVERT
        )
        copy("smart_punctuation_direct_digit", SettingKeys.InputSmartPunctuationDirectDigit.STORAGE, true)
        copy("smart_punctuation_direct_letter", SettingKeys.InputSmartPunctuationDirectLetter.STORAGE, true)
        copy("traditional_chinese_output", SettingKeys.InputCharacterSet.STORAGE, false)
    }

    private fun appearance() {
        values[SettingKeys.AppearanceThemeMode.STORAGE] = preferences.text("theme", "system")
            .takeIf { it == "light" || it == "dark" } ?: "system"
        values[SettingKeys.AndroidSoundMode.STORAGE] =
            if (feedback.flag("soundEnabled", ReleasedDefaults.SOUND)) SOUND_ON else SOUND_OFF
        val volume = preferences.group("plugins").group("key_sound").optInt("volume", RELEASED_VOLUME)
        values[SettingKeys.AndroidSoundVolume.STORAGE] = volume.coerceIn(1, LOUDEST)
        values[SettingKeys.AndroidHapticMode.STORAGE] =
            if (feedback.flag("hapticsEnabled", ReleasedDefaults.HAPTICS)) SOUND_ON else SOUND_OFF
        values[SettingKeys.AndroidPopupOnKeyPress.STORAGE] = android.flag("platform.android.key_popup", true)
        values[SettingKeys.AndroidSpaceSwipeCursor.STORAGE] = android.flag("platform.android.space_cursor", true)
        values[SettingKeys.AndroidSwipeSymbolDirection.STORAGE] = when {
            !android.flag("platform.android.swipe_down_symbols", ReleasedDefaults.SWIPE_DOWN_SYMBOLS) -> SWIPE_NONE

            android.text(
                "platform.android.swipe_symbols_direction",
                ReleasedDefaults.SWIPE_DIRECTION
            ) == "down" -> SWIPE_DOWN

            else -> SWIPE_UP
        }
        values[SettingKeys.AndroidOneHanded.STORAGE] = android.text("platform.android.one_handed", "off")
        spellingPlace()
        val rawKeys = preferences.flag("shuangpin_preedit_uses_raw", true)
        if (!rawKeys) values[SettingKeys.AppearanceTsfPreeditShuangpinQuanpin.STORAGE] = true
        values[SettingKeys.AppearanceCandidateWindowPreeditShuangpinQuanpin.STORAGE] = !rawKeys
    }

    private fun spellingPlace() {
        val aboveKeyboard = preferences.flag("touch_spelling_editor_above_keyboard", false) &&
            preferences.flag("touch_spelling_editor", true)
        if (preferences.text("touch_spelling_position", "editor") != "candidate_bar" && !aboveKeyboard) return
        values[SettingKeys.AppearanceTsfPreeditStyle.STORAGE] = "empty"
        values[SettingKeys.AppearanceCandidateWindowPreeditStyle.STORAGE] = "pinyin"
    }

    private fun voice() {
        val voice = preferences.group("voice_input")
        values[SettingKeys.VoiceInputVoiceInput.STORAGE] = voice.flag("enabled", true)
        values[SettingKeys.VoiceInputPolishText.STORAGE] =
            voice.flag("polish_enabled", false) || voice.flag("polish_text", false)
        recognizer(voice)
        polisher(voice)
    }

    private fun recognizer(voice: JSONObject) {
        val name = voice.text("asr_provider", "local")
        val provider = AsrProvider.values().firstOrNull { it.id == name }
        if (provider == null) {
            unsupported += Note(NoteKind.ASR, name)
            return
        }
        values[SettingKeys.VoiceInputAsrProvider.STORAGE] = provider.id
        val endpoint = voice.text("asr_endpoint", "")
        if (!foreignEndpoint(
                provider,
                endpoint
            )
        ) {
            filled(voice, "asr_endpoint", SettingKeys.VoiceInputAsrEndpoint.STORAGE)
        }
        filled(voice, "asr_model", SettingKeys.VoiceInputAsrModel.STORAGE)
        filled(voice, "asr_resource_id", SettingKeys.VoiceInputAsrResourceId.STORAGE)
        filled(voice, "doubao_auth_mode", SettingKeys.VoiceInputDoubaoAuthMode.STORAGE)
        filled(voice, "language", SettingKeys.VoiceInputLanguage.STORAGE)
    }

    private fun polisher(voice: JSONObject) {
        val name = voice.text("polish_provider", "")
        val provider = polishProvider(name, voice.text("polish_endpoint", ""))
        if (provider != null) {
            values[SettingKeys.VoiceInputPolishProvider.STORAGE] = provider.id
        } else if (name.isNotEmpty()) {
            unsupported += Note(NoteKind.POLISH, name)
            return
        }
        filled(voice, "polish_endpoint", SettingKeys.VoiceInputPolishEndpoint.STORAGE)
        filled(voice, "polish_model", SettingKeys.VoiceInputPolishModel.STORAGE)
        currentModel(voice)
        filled(voice, "polish_thinking", SettingKeys.VoiceInputPolishThinking.STORAGE)
        filled(voice, "polish_prompt_id", SettingKeys.VoiceInputPolishPromptId.STORAGE)
        filled(voice, "polish_prompt_custom_1", SettingKeys.VoiceInputPolishPromptCustom1.STORAGE)
        filled(voice, "polish_prompt_custom_2", SettingKeys.VoiceInputPolishPromptCustom2.STORAGE)
        filled(voice, "polish_prompt_custom_3", SettingKeys.VoiceInputPolishPromptCustom3.STORAGE)
    }

    private fun network() {
        val disk = oldWebdav(preferences).firstOrNull() ?: return
        values[SettingKeys.SyncWebdavUrl.STORAGE] = disk.url
        values[SettingKeys.SyncWebdavUsername.STORAGE] = disk.username
        values[SettingKeys.SyncBackend.STORAGE] = "webdav"
    }

    private fun candidateTranslations() {
        val glossed = preferences.flag("candidate_english_gloss", false)
        val ownWords = ownTranslations && preferences.flag("candidate_translations", true)
        if (!glossed && !ownWords) return
        values[SettingKeys.GeneralCandidateTranslations.STORAGE] = true
        values[SettingKeys.GeneralEnglishCandidateTranslations.STORAGE] = true
    }

    private fun missingFeatures() {
        val translation = TRANSLATION_KEYS.any { preferences.group(it.section).text(it.field, "").isNotEmpty() }
        if (translation) unsupported += Note(NoteKind.FEATURE_TRANSLATION)
        val assistant = planAi(preferences)
        values += assistant.values
        if (assistant.providerMissing) unsupported += Note(NoteKind.FEATURE_AI)
        if (assistant.unplacedKey != null) unsupported += Note(NoteKind.AI_KEY_UNPLACED)
        if (preferences.flag("translation_ai", false)) unsupported += Note(NoteKind.TRANSLATION_AI)
    }

    private fun filled(group: JSONObject, old: String, key: String) {
        val value = group.text(old, "")
        if (value.isNotBlank()) values[key] = value
    }

    private fun copy(old: String, key: String, default: Boolean) {
        values[key] = preferences.flag(old, default)
    }
}

internal fun replacementFor(model: String, endpoint: String): String =
    RETIRED_MODELS[model]?.takeIf { endpoint.isEmpty() || servedByVolcengine(endpoint) } ?: model

private fun servedByVolcengine(endpoint: String): Boolean {
    val host = host(endpoint) ?: return false
    return host == VOLCENGINE_HOST || host.endsWith(".$VOLCENGINE_HOST")
}

internal fun polishProvider(name: String, endpoint: String): PolishProvider? {
    val renamed = RENAMED_POLISH[name]
    if (renamed != null) {
        return renamed.takeIf { endpoint.isEmpty() || host(endpoint) == host(it.endpoint) }
    }
    return PolishProvider.values().firstOrNull { it.id == name }
}

private fun host(address: String): String? = runCatching { URI(address.trim()).host }.getOrNull()

private fun JSONObject.flag(key: String, default: Boolean): Boolean = opt(key) as? Boolean ?: default

internal fun JSONObject.text(key: String, default: String): String = opt(key) as? String ?: default

private fun JSONObject.number(key: String, default: Int, range: IntRange): Int =
    ((opt(key) as? Number)?.toInt() ?: default).coerceIn(range.first, range.last)

internal fun JSONObject.group(key: String): JSONObject = optJSONObject(key) ?: JSONObject()

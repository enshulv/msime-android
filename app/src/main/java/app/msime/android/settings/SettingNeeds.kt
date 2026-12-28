/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import android.content.Context
import app.msime.android.R

interface SettingAsset {
    val name: String

    fun installed(context: Context): Boolean
}

const val NEURAL_MODEL_ASSET = "neural-model"

class SettingFacts(
    private val store: SettingsStore,
    private val customSkins: () -> List<Boolean>,
    private val deepSeek: (String) -> Boolean,
    private val asset: (String) -> Boolean
) {
    private val voice = VoiceSettings(store)

    val customSkinOnEverySide: Boolean get() = customSkins().all { it }

    val customSkinOnOneSide: Boolean get() = customSkins().distinct().size > 1

    val recognizer: AsrProvider get() = voice.asrProvider

    val localModel: String get() = voice.localModel

    val polishesWithDeepSeek: Boolean get() = deepSeek(voice.polishEndpoint)

    fun on(setting: BooleanSetting): Boolean = store.read(setting)

    fun number(setting: IntSetting): Int = store.read(setting)

    fun chosen(setting: ChoiceSetting): String = store.choose(setting)

    fun installed(name: String): Boolean = asset(name)
}

enum class Effect { BLOCK, HIDE, NOTE }

class Need(
    val reason: Int,
    val about: List<String> = emptyList(),
    val effect: Effect = Effect.BLOCK,
    val options: Set<Any> = emptySet(),
    val choice: String = "",
    val met: SettingFacts.() -> Boolean
)

object SettingNeeds {
    private const val VOICE_CHECK_ENTRY = "app.msime.android.home.VoiceCheckActivity"
    private const val AI_ACCOUNT_ENTRY = "app.msime.android.online.AiAccountActivity"
    private val direct = SettingKeys.HelpcodeShuangpinDirectHelpcode
    private val directSlash = SettingKeys.HelpcodeShuangpinDirectHelpcodeSlash
    private val directUppercase = SettingKeys.HelpcodeShuangpinDirectHelpcodeUppercase
    private val endTrigger = SettingKeys.HelpcodeShuangpinDirectHelpcodeEndTrigger
    private val tail = SettingKeys.HelpcodeShuangpinHelpcode
    private val attached = SettingKeys.HelpcodeShuangpinHelpcodeDirect
    private val tailBacktick = SettingKeys.HelpcodeShuangpinHelpcodeTriggerBacktick
    private val tailSemicolon = SettingKeys.HelpcodeShuangpinHelpcodeTriggerSemicolon
    private val tailUppercase = SettingKeys.HelpcodeShuangpinHelpcodeTriggerUppercase
    private val mid = SettingKeys.HelpcodeShuangpinMidSentenceHelpcode
    private val slashMark = SettingKeys.InputEnumerationCommaSlash
    private val backslashMark = SettingKeys.InputEnumerationCommaBackslash

    private val exclusive: Map<String, List<String>> = mapOf(
        direct.KEY to listOf(tail.KEY, mid.KEY),
        tail.KEY to listOf(direct.KEY),
        mid.KEY to listOf(direct.KEY)
    )

    fun turnsOff(key: String): List<String> = exclusive[key].orEmpty()

    fun of(key: String): List<Need> = needs[key].orEmpty()

    private val needs: Map<String, List<Need>> by lazy {
        val behind = behindFeatures()
        val rest = appearance() + input() + helpcode() + paging() + candidates() + services()
        (behind.keys + rest.keys).associateWith { behind[it].orEmpty() + rest[it].orEmpty() }
    }

    private fun appearance(): Map<String, List<Need>> {
        val skin = listOf(
            Need(R.string.need_built_in_theme) { !customSkinOnEverySide },
            Need(R.string.note_skin_one_side, effect = Effect.NOTE) { !customSkinOnOneSide }
        )
        val shuangpin = scheme(ChineseScheme.SHUANGPIN, R.string.need_scheme_shuangpin)
        val vibrating = Need(R.string.need_haptics, listOf(SettingKeys.AndroidHapticMode.KEY)) {
            number(SettingKeys.AndroidHapticMode) != SettingsStore.FEEDBACK_DISABLED
        }
        return mapOf(
            SettingKeys.AndroidVibrateMs.KEY to listOf(vibrating),
            SettingKeys.AndroidVibrateLongMs.KEY to listOf(vibrating),
            SettingKeys.AndroidKeyBorder.KEY to skin,
            SettingKeys.AndroidKeyBorderStroke.KEY to skin + turnedOn(SettingKeys.AndroidKeyBorder),
            SettingKeys.AndroidKeyRadius.KEY to skin,
            SettingKeys.AppearanceFirstCandidateBackground.KEY to skin,
            SettingKeys.AndroidVibrateAmplitude.KEY to listOf(
                vibrating,
                Need(R.string.need_above_zero, listOf(SettingKeys.AndroidVibrateMs.KEY)) {
                    number(SettingKeys.AndroidVibrateMs) > 0 || number(SettingKeys.AndroidVibrateLongMs) > 0
                }
            ),
            SettingKeys.AppearanceCandidateWindowPreeditShuangpinQuanpin.KEY to listOf(
                shuangpin,
                Need(R.string.need_preedit_shuangpin, listOf(SettingKeys.InputShuangpinPreeditMode.KEY)) {
                    chosen(SettingKeys.InputShuangpinPreeditMode) != SettingKeys.InputShuangpinPreeditMode.VALUES[1]
                }
            )
        )
    }

    private fun input(): Map<String, List<Need>> {
        val shuangpin = scheme(ChineseScheme.SHUANGPIN, R.string.need_scheme_shuangpin)
        val wubi = scheme(ChineseScheme.WUBI, R.string.need_scheme_wubi, Effect.HIDE)
        val wubiKeys = listOf(
            SettingKeys.InputWubiSchema.KEY,
            SettingKeys.InputWubiCodeHint.KEY,
            SettingKeys.InputWubiFifthCodeTopCommit.KEY,
            SettingKeys.InputWubiFourCodeAutoCommit.KEY,
            SettingKeys.InputWubiMixedPinyin.KEY,
            SettingKeys.InputWubiZMode.KEY,
            SettingKeys.FrequencyAdjustmentWubiMode.KEY
        )
        val commented = turnedOn(SettingKeys.AndroidShowCandidateComment)
        fun withPinyinMixed(reason: Int) = Need(reason, listOf(SettingKeys.InputWubiMixedPinyin.KEY)) {
            on(SettingKeys.InputWubiMixedPinyin)
        }
        val mid = SettingKeys.HelpcodeShuangpinMidSentenceHelpcode
        val shuangpinHelpcodes = listOf(tail, mid, direct)
        val shuangpinHelping = Need(R.string.need_any_helpcode, shuangpinHelpcodes.map { it.storageKey() }) {
            shuangpinHelpcodes.any { on(it) }
        }
        return wubiKeys.associateWith { listOf(wubi) } + mapOf(
            SettingKeys.InputWubiCodeHint.KEY to listOf(wubi, withPinyinMixed(R.string.need_on), commented),
            SettingKeys.InputWubiFifthCodeTopCommit.KEY to listOf(wubi, withPinyinMixed(R.string.need_wubi_mixed)),
            SettingKeys.FrequencyAdjustmentWubiMode.KEY to listOf(wubi, turnedOn(SettingKeys.AndroidLearning)),
            SettingKeys.HelpcodeShowQpHelpcodeInCandidateWindow.KEY to
                listOf(turnedOn(SettingKeys.HelpcodeQuanpinHelpcode), commented),
            SettingKeys.HelpcodeShowSpHelpcodeInCandidateWindow.KEY to listOf(shuangpinHelping, commented),
            SettingKeys.UtilityJianpinMode.KEY to listOf(shuangpin),
            SettingKeys.KeybindingsCommitPinyinShiftEnter.KEY to listOf(shuangpin),
            backslashMark.KEY to listOf(
                lastMark(backslashMark, slashMark),
                Need(R.string.note_no_mark, effect = Effect.NOTE) { on(backslashMark) || on(slashMark) }
            ),
            slashMark.KEY to listOf(lastMark(slashMark, backslashMark)),
            SettingKeys.InputChineseAsciiSpacingWithinWord.KEY to
                listOf(turnedOn(SettingKeys.InputChineseAsciiSpacing)),
            SettingKeys.AndroidChinesePunctuation.KEY to listOf(
                Need(R.string.need_punctuation_follow, listOf(SettingKeys.InputPunctuationLock.KEY)) {
                    chosen(SettingKeys.InputPunctuationLock) == SettingKeys.InputPunctuationLock.DEFAULT
                }
            ),
            SettingKeys.InputQuanpinQuoteSelectsThird.KEY to
                listOf(turnedOn(SettingKeys.InputSecondThirdSemicolonQuote)),
            SettingKeys.InputWordToCharacterKeys.KEY to listOf(
                pagingTakes(SettingKeys.GeneralPagingBrackets, "brackets", R.string.need_paging_brackets),
                pagingTakes(SettingKeys.GeneralPagingMinusEqual, "minus_equal", R.string.need_paging_minus_equal)
            )
        )
    }

    private fun helpcode(): Map<String, List<Need>> {
        val noDirect = Need(R.string.need_off, listOf(direct.KEY)) { !on(direct) }
        val tailOn = turnedOn(tail)
        val notAttached = Need(R.string.need_off, listOf(attached.KEY)) { on(direct) || !on(attached) }
        val endKeyNoDirect = Need(R.string.need_off_or_end_trigger, listOf(direct.KEY, endTrigger.KEY)) {
            !on(direct) || on(endTrigger)
        }
        val endKeyTail = Need(R.string.need_on, listOf(tail.KEY)) { on(direct) || on(tail) }
        fun lastTrigger(own: BooleanSetting) = Need(R.string.need_last_trigger) {
            val others = listOf(tailBacktick, tailSemicolon, tailUppercase) - own
            on(direct) || !on(own) || others.any { on(it) }
        }
        val overridden = listOf(
            Need(R.string.note_overridden, listOf(direct.KEY), Effect.NOTE) { !on(direct) || !on(tail) },
            Need(R.string.note_turns_off, listOf(direct.KEY), Effect.NOTE) { !on(direct) || on(tail) }
        )
        val overriddenMid = listOf(
            Need(R.string.note_overridden, listOf(direct.KEY), Effect.NOTE) { !on(direct) || !on(mid) },
            Need(R.string.note_turns_off, listOf(direct.KEY), Effect.NOTE) { !on(direct) || on(mid) }
        )
        val directOn = turnedOn(direct)
        val midKeys = listOf(
            SettingKeys.HelpcodeShuangpinMidSentenceHelpcodeBacktick.KEY,
            SettingKeys.HelpcodeShuangpinMidSentenceHelpcodeSemicolon.KEY,
            SettingKeys.HelpcodeShuangpinMidSentenceHelpcodeUppercase.KEY
        )
        fun lastEnding(own: BooleanSetting, other: BooleanSetting) =
            Need(R.string.need_last_ending, listOf(other.storageKey())) { !on(own) || on(other) }
        return midKeys.associateWith { listOf(noDirect, turnedOn(mid)) } + mapOf(
            tail.KEY to overridden,
            mid.KEY to overriddenMid,
            direct.KEY to listOf(
                Need(R.string.note_turns_off_both, listOf(tail.KEY, mid.KEY), Effect.NOTE) {
                    on(direct) || (!on(tail) && !on(mid))
                }
            ),
            attached.KEY to listOf(noDirect, tailOn),
            tailBacktick.KEY to listOf(endKeyNoDirect, endKeyTail, notAttached, lastTrigger(tailBacktick)),
            tailSemicolon.KEY to listOf(
                endKeyNoDirect,
                endKeyTail,
                notAttached,
                lastTrigger(tailSemicolon),
                Need(R.string.note_no_trigger, effect = Effect.NOTE) {
                    on(direct) || on(tailBacktick) || on(tailSemicolon) || on(tailUppercase)
                }
            ),
            tailUppercase.KEY to listOf(noDirect, tailOn, notAttached, lastTrigger(tailUppercase)),
            directSlash.KEY to listOf(
                directOn,
                lastEnding(directSlash, directUppercase),
                Need(R.string.note_no_ending, effect = Effect.NOTE) { on(directSlash) || on(directUppercase) }
            ),
            directUppercase.KEY to listOf(directOn, lastEnding(directUppercase, directSlash)),
            endTrigger.KEY to listOf(directOn)
        )
    }

    private fun paging(): Map<String, List<Need>> {
        val helpcodes = listOf(SettingKeys.HelpcodeQuanpinHelpcode, tail, direct)
        val helping = Need(R.string.need_any_helpcode, helpcodes.map { it.storageKey() }) { helpcodes.any { on(it) } }
        return listOf(
            SettingKeys.HelpcodePagingHelpcodeMinusEqual.KEY to SettingKeys.GeneralPagingMinusEqual,
            SettingKeys.HelpcodePagingHelpcodeCommaPeriod.KEY to SettingKeys.GeneralPagingCommaPeriod,
            SettingKeys.HelpcodePagingHelpcodeBrackets.KEY to SettingKeys.GeneralPagingBrackets,
            SettingKeys.HelpcodePagingHelpcodeTab.KEY to SettingKeys.GeneralPagingTab,
            SettingKeys.HelpcodePagingHelpcodePageUpDown.KEY to SettingKeys.GeneralPagingPageUpDown
        ).associate { (key, turning) -> key to listOf(turnedOn(turning), helping) }
    }

    private fun candidates(): Map<String, List<Need>> {
        val mixing = turnedOn(SettingKeys.UtilityMixedCandidates)
        val mixed = listOf(
            SettingKeys.GeneralCnEnMixedInput.KEY,
            SettingKeys.GeneralCnEnMixedInputMinChars.KEY,
            SettingKeys.GeneralCnEnMixedInputFirstPageCount.KEY,
            SettingKeys.GeneralEmojiMixedInput.KEY,
            SettingKeys.GeneralKaomojiMixedInput.KEY,
            SettingKeys.GeneralSymbolMixedInput.KEY,
            SettingKeys.UtilityDateTimeCandidates.KEY,
            SettingKeys.UtilityQuickPhraseCandidates.KEY,
            SettingKeys.UtilityQuickPhraseFrequency.KEY,
            SettingKeys.AndroidNineKeyEnglish.KEY
        )
        val modes = listOf(
            SettingKeys.FrequencyAdjustmentMode to SettingKeys.FrequencyAdjustmentMode.VALUES,
            SettingKeys.FrequencyAdjustmentWubiMode to SettingKeys.FrequencyAdjustmentWubiMode.VALUES,
            SettingKeys.FrequencyAdjustmentJapaneseMode to SettingKeys.FrequencyAdjustmentJapaneseMode.VALUES
        )
        fun SettingFacts.frequencyModes() = modes.map { (setting, names) -> names.getOrNull(number(setting)) }
        val neural = Need(R.string.need_neural_model) { installed(NEURAL_MODEL_ASSET) }
        val learning = turnedOn(SettingKeys.AndroidLearning)
        return mixed.associateWith { listOf(mixing) } + mapOf(
            SettingKeys.UtilityDateTimeMenu.KEY to listOf(mixing, turnedOn(SettingKeys.UtilityDateTimeCandidates)),
            SettingKeys.FrequencyAdjustmentJapaneseMode.KEY to listOf(learning),
            SettingKeys.FrequencyAdjustmentTriggerCount.KEY to listOf(
                Need(R.string.need_learning_mode) { frequencyModes().any { it != "disabled" } }
            ),
            SettingKeys.FrequencyAdjustmentLinearStep.KEY to listOf(
                Need(R.string.need_linear_mode, effect = Effect.HIDE) { "linear" in frequencyModes() }
            ),
            SettingKeys.AssociationSentenceNeuralKeyboard.KEY to listOf(neural),
            SettingKeys.AssociationContextCandidateRerank.KEY to listOf(neural)
        )
    }

    private fun services(): Map<String, List<Need>> {
        val language = listOf(
            Need(R.string.need_provider_language) { !recognizer.cloud || recognizer.takesLanguage },
            Need(R.string.need_model_language) {
                recognizer.cloud || localModel == LANGUAGE_AWARE_LOCAL_MODEL
            },
            Need(R.string.note_model_language_english, effect = Effect.NOTE) { recognizer.cloud }
        )
        return mapOf(
            SettingKeys.VoiceInputLanguage.KEY to language,
            SettingKeys.VoiceInputAsrModel.KEY to listOf(
                Need(R.string.need_upload_provider, listOf(SettingKeys.VoiceInputAsrProvider.KEY)) {
                    recognizer.cloud && !recognizer.streaming
                }
            ),
            SettingKeys.VoiceInputPolishThinking.KEY to listOf(
                Need(R.string.need_deepseek) { polishesWithDeepSeek }
            ),
            SettingKeys.TencentTmtTargetLanguage.KEY to listOf(
                onlineTarget(
                    SettingKeys.TranslationProvider,
                    SettingKeys.TranslationProvider.KEY,
                    SettingKeys.TencentTmtTargetLanguage
                )
            ),
            SettingKeys.TranslationEnglishTargetLanguage.KEY to listOf(
                onlineTarget(
                    SettingKeys.TranslationEnglishProvider,
                    SettingKeys.TranslationEnglishProvider.KEY,
                    SettingKeys.TranslationEnglishTargetLanguage
                )
            ),
            SettingKeys.GeneralCandidateTranslationPhonetics.KEY to listOf(
                turnedOn(SettingKeys.GeneralCandidateTranslations),
                Need(R.string.need_english_target, listOf(SettingKeys.TencentTmtTargetLanguage.KEY)) {
                    chosen(SettingKeys.TencentTmtTargetLanguage) == "en"
                }
            )
        )
    }

    private fun behindFeatures(): Map<String, List<Need>> {
        val shuangpin = scheme(ChineseScheme.SHUANGPIN, R.string.need_scheme_shuangpin, Effect.HIDE)
        return voiceServices() + onlineServices() +
            mapOf(SettingKeys.InputShuangpinSchema.KEY to listOf(shuangpin))
    }

    private fun voiceServices(): Map<String, List<Need>> {
        val voice = SettingKeys.VoiceInputVoiceInput
        val provider = SettingKeys.VoiceInputAsrProvider.KEY
        val polishing = SettingKeys.VoiceInputPolishText
        val polisher = SettingKeys.VoiceInputPolishProvider
        val spoken = shownWhen(R.string.need_on, listOf(voice.storageKey())) { on(voice) }
        val uploaded = listOf(
            spoken,
            shownWhen(R.string.need_cloud_recognizer, listOf(provider)) { recognizer.cloud }
        )
        val onDevice = listOf(
            spoken,
            shownWhen(R.string.need_chosen, listOf(provider), AsrProvider.LOCAL.id) { !recognizer.cloud }
        )
        val polished = listOf(spoken, shownWhen(R.string.need_on, listOf(polishing.storageKey())) { on(polishing) })
        val doubao = listOf(
            spoken,
            shownWhen(R.string.need_chosen, listOf(provider), AsrProvider.DOUBAO.id) {
                recognizer == AsrProvider.DOUBAO
            }
        )
        val legacy = doubao + shownWhen(
            R.string.need_chosen,
            listOf(SettingKeys.VoiceInputDoubaoAuthMode.KEY),
            SettingKeys.VoiceInputDoubaoAuthMode.VALUES[1]
        ) { chosen(SettingKeys.VoiceInputDoubaoAuthMode) == SettingKeys.VoiceInputDoubaoAuthMode.VALUES[1] }
        val recognizerKeys = AsrProvider.values().mapNotNull { wanted ->
            val key = wanted.tokenKey() ?: return@mapNotNull null
            key to listOf(
                spoken,
                shownWhen(R.string.need_chosen, listOf(provider), wanted.id) { recognizer == wanted }
            )
        }
        val polisherKeys = PolishProvider.values().map { wanted ->
            wanted.tokenKey() to polished + shownWhen(R.string.need_chosen, listOf(polisher.KEY), wanted.id) {
                chosen(polisher) == wanted.id
            }
        }
        return listOf(
            SettingKeys.VoiceInputAsrProvider.KEY,
            SettingKeys.VoiceInputLanguage.KEY,
            polishing.storageKey(),
            VOICE_CHECK_ENTRY
        ).associateWith { listOf(spoken) } +
            listOf(SettingKeys.VoiceInputAsrEndpoint.KEY, SettingKeys.VoiceInputAsrModel.KEY)
                .associateWith { uploaded } +
            mapOf(SettingKeys.VoiceInputLocalAsrModel.KEY to onDevice) +
            listOf(
                SettingKeys.VoiceInputDoubaoAuthMode.KEY,
                SettingKeys.VoiceInputDoubaoBoostingTableId.KEY,
                SettingKeys.VoiceInputDoubaoEnablePunc.KEY,
                SettingKeys.VoiceInputDoubaoEnableItn.KEY,
                SettingKeys.VoiceInputDoubaoEnableDdc.KEY,
                SettingKeys.VoiceInputDoubaoEnableNonstream.KEY,
                SettingKeys.VoiceInputAsrResourceId.KEY
            ).associateWith { doubao } +
            mapOf(SettingKeys.VoiceInputAsrAppKey.KEY to legacy) +
            listOf(
                polisher.KEY,
                SettingKeys.VoiceInputPolishPromptId.KEY,
                SettingKeys.VoiceInputPolishPromptCustom1.KEY,
                SettingKeys.VoiceInputPolishPromptCustom2.KEY,
                SettingKeys.VoiceInputPolishPromptCustom3.KEY,
                SettingKeys.VoiceInputPolishEndpoint.KEY,
                SettingKeys.VoiceInputPolishModel.KEY,
                SettingKeys.VoiceInputPolishThinking.KEY
            ).associateWith { polished } +
            recognizerKeys + polisherKeys
    }

    private fun onlineServices(): Map<String, List<Need>> {
        val chinese = SettingKeys.GeneralCandidateTranslations
        val english = SettingKeys.GeneralEnglishCandidateTranslations
        val suggesting = SettingKeys.AiAssistantEnabled
        val chineseOn = shownWhen(R.string.need_on, listOf(chinese.storageKey())) { on(chinese) }
        val englishOn = shownWhen(R.string.need_on, listOf(english.storageKey())) { on(english) }
        val translating = shownWhen(R.string.need_on_either, listOf(chinese.storageKey(), english.storageKey())) {
            on(chinese) || on(english)
        }
        fun served(provider: String) = listOf(
            translating,
            shownWhen(R.string.need_chosen, listOf(SettingKeys.TranslationProvider.KEY), provider) {
                uses(provider)
            }
        )
        val suggestions = shownWhen(R.string.need_on, listOf(suggesting.storageKey())) { on(suggesting) }
        val account = shownWhen(R.string.need_on, listOf(suggesting.storageKey())) { on(suggesting) || uses("ai") }
        return listOf(
            SettingKeys.TranslationProvider.KEY,
            SettingKeys.TencentTmtTargetLanguage.KEY,
            SettingKeys.GeneralCandidateTranslationSingleSense.KEY,
            SettingKeys.GeneralCandidateTranslationPhonetics.KEY,
            SettingKeys.GeneralCandidateTranslationShowPos.KEY
        ).associateWith { listOf(chineseOn) } +
            listOf(
                SettingKeys.TranslationEnglishProvider.KEY,
                SettingKeys.TranslationEnglishTargetLanguage.KEY,
                SettingKeys.GeneralEnglishCandidateTranslationSingleSense.KEY,
                SettingKeys.GeneralEnglishCandidatePhonetics.KEY,
                SettingKeys.GeneralEnglishCandidateTranslationShowPos.KEY
            ).associateWith { listOf(englishOn) } +
            listOf(
                SecretKeys.TencentTmtSecretId.KEY,
                SecretKeys.TencentTmtSecretKey.KEY,
                SettingKeys.TencentTmtRegion.KEY
            )
                .associateWith { served("tencent") } +
            listOf(SecretKeys.AliyunMtSecretId.KEY, SecretKeys.AliyunMtSecretKey.KEY)
                .associateWith { served("aliyun") } +
            listOf(SecretKeys.NiutransAppId.KEY, SecretKeys.NiutransApikey.KEY)
                .associateWith { served("niutrans") } +
            listOf(SettingKeys.CustomTranslationEndpoint.KEY, SecretKeys.CustomTranslationApiKey.KEY)
                .associateWith { served("custom") } +
            mapOf(SettingKeys.BilibiliTranslateModel.KEY to served("bilibili")) +
            listOf(
                SettingKeys.AiAssistantCandidatePosition.KEY,
                SettingKeys.AiAssistantCandidateLimit.KEY,
                SettingKeys.AiAssistantJsonMode.KEY,
                SettingKeys.AiAssistantThinking.KEY,
                SettingKeys.AiAssistantPromptId.KEY,
                SettingKeys.AiAssistantPromptCustom1.KEY,
                SettingKeys.AiAssistantPromptCustom2.KEY,
                SettingKeys.AiAssistantPromptCustom3.KEY
            ).associateWith { listOf(suggestions) } +
            mapOf(AI_ACCOUNT_ENTRY to listOf(account))
    }

    private fun SettingFacts.uses(provider: String): Boolean =
        (on(SettingKeys.GeneralCandidateTranslations) && chosen(SettingKeys.TranslationProvider) == provider) ||
            (
                on(SettingKeys.GeneralEnglishCandidateTranslations) &&
                    chosen(SettingKeys.TranslationEnglishProvider) == provider
                )

    private fun shownWhen(reason: Int, about: List<String>, choice: String = "", met: SettingFacts.() -> Boolean) =
        Need(reason, about, Effect.HIDE, choice = choice, met = met)

    private fun turnedOn(setting: BooleanSetting) = Need(R.string.need_on, listOf(setting.storageKey())) { on(setting) }

    private fun scheme(wanted: ChineseScheme, reason: Int, effect: Effect = Effect.BLOCK) =
        Need(reason, listOf(SettingKeys.InputSchema.KEY), effect) { number(SettingKeys.InputSchema) == wanted.stored }

    private fun lastMark(own: BooleanSetting, other: BooleanSetting) =
        Need(R.string.need_last_mark, listOf(other.storageKey())) { !on(own) || on(other) }

    private fun pagingTakes(paging: BooleanSetting, option: String, reason: Int) =
        Need(reason, listOf(paging.storageKey()), options = setOf(option)) { !on(paging) }

    private fun onlineTarget(provider: ChoiceSetting, providerKey: String, target: ChoiceSetting) = Need(
        R.string.need_online_translation,
        listOf(providerKey),
        options = (target.choices - target.fallback).toSet()
    ) { chosen(provider) != provider.fallback }

    private fun BooleanSetting.storageKey(): String = keys.getValue(storage)

    private val keys: Map<String, String> by lazy { SettingCatalog.entries.associate { it.storage to it.key } }
}

package app.msime.android.services.translation

import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.choose
import app.msime.android.settings.read

data class TranslationPreferences(
    val chineseOn: Boolean = SettingKeys.GeneralCandidateTranslations.DEFAULT,
    val englishOn: Boolean = SettingKeys.GeneralEnglishCandidateTranslations.DEFAULT,
    val chineseShowPos: Boolean = SettingKeys.GeneralCandidateTranslationShowPos.DEFAULT,
    val chineseSingleSense: Boolean = SettingKeys.GeneralCandidateTranslationSingleSense.DEFAULT,
    val chinesePhonetics: Boolean = SettingKeys.GeneralCandidateTranslationPhonetics.DEFAULT,
    val englishShowPos: Boolean = SettingKeys.GeneralEnglishCandidateTranslationShowPos.DEFAULT,
    val englishSingleSense: Boolean = SettingKeys.GeneralEnglishCandidateTranslationSingleSense.DEFAULT,
    val englishPhonetics: Boolean = SettingKeys.GeneralEnglishCandidatePhonetics.DEFAULT,
    val chineseProvider: String = SettingKeys.TranslationProvider.DEFAULT,
    val englishProvider: String = SettingKeys.TranslationEnglishProvider.DEFAULT,
    val chineseTarget: String = SettingKeys.TencentTmtTargetLanguage.DEFAULT,
    val englishTarget: String = SettingKeys.TranslationEnglishTargetLanguage.DEFAULT,
    val bilibiliModel: String = SettingKeys.BilibiliTranslateModel.DEFAULT,
    val tencentRegion: String = SettingKeys.TencentTmtRegion.DEFAULT,
    val customEndpoint: String = SettingKeys.CustomTranslationEndpoint.DEFAULT
)

fun SettingsStore.translationPreferences(): TranslationPreferences = TranslationPreferences(
    chineseOn = read(SettingKeys.GeneralCandidateTranslations),
    englishOn = read(SettingKeys.GeneralEnglishCandidateTranslations),
    chineseShowPos = read(SettingKeys.GeneralCandidateTranslationShowPos),
    chineseSingleSense = read(SettingKeys.GeneralCandidateTranslationSingleSense),
    chinesePhonetics = read(SettingKeys.GeneralCandidateTranslationPhonetics),
    englishShowPos = read(SettingKeys.GeneralEnglishCandidateTranslationShowPos),
    englishSingleSense = read(SettingKeys.GeneralEnglishCandidateTranslationSingleSense),
    englishPhonetics = read(SettingKeys.GeneralEnglishCandidatePhonetics),
    chineseProvider = choose(SettingKeys.TranslationProvider),
    englishProvider = choose(SettingKeys.TranslationEnglishProvider),
    chineseTarget = choose(SettingKeys.TencentTmtTargetLanguage),
    englishTarget = choose(SettingKeys.TranslationEnglishTargetLanguage),
    bilibiliModel = choose(SettingKeys.BilibiliTranslateModel),
    tencentRegion = read(SettingKeys.TencentTmtRegion).orEmpty(),
    customEndpoint = read(SettingKeys.CustomTranslationEndpoint).orEmpty()
)

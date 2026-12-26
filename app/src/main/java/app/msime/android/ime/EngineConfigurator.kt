/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import android.os.Handler
import android.os.Looper
import app.msime.android.core.AssetInstaller
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.loadConversionTables
import app.msime.android.engine.setRegion
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import java.io.File
import java.util.Locale

class EngineConfigurator(
    private val context: Context,
    private val settings: SettingsStore,
    private val onConversionReady: () -> Unit
) {
    private var loadedWubiVersion = -1
    private var conversionRequested = false
    private var loadedHelpcode = -1

    private fun loadConversionTables(engine: MsimeEngine) {
        if (conversionRequested) return
        conversionRequested = true
        val main = Handler(Looper.getMainLooper())
        Thread({
            engine.loadConversionTables(AssetInstaller.conversionDir(context).absolutePath)
            main.post(onConversionReady)
        }, "msime-conversion").start()
    }

    fun apply(engine: MsimeEngine, keyboardType: Int) {
        engine.setRegion(Locale.getDefault().country)
        loadConversionTables(engine)
        val scheme: Int
        var grid = MsimeEngine.GRID_NINE_KEY
        if (keyboardType == SettingsStore.KEYBOARD_26) {
            scheme = fullKeyboardScheme(settings)
            engine.setShuangpin(settings.shuangpinScheme())
            if (scheme == MsimeEngine.SCHEME_WUBI) {
                val version = settings.getInt(SettingKeys.InputWubiSchema.STORAGE, SettingKeys.InputWubiSchema.DEFAULT)
                if (version != loadedWubiVersion) {
                    val file = if (version == 1) {
                        "wubi98.dict"
                    } else if (version == 2) {
                        "wubixsj.dict"
                    } else {
                        "wubi.dict"
                    }
                    engine.loadWubi(File(AssetInstaller.dictDir(context), file).absolutePath)
                    loadedWubiVersion = version
                }
            }
        } else {
            scheme = MsimeEngine.SCHEME_NINE_KEY
            if (keyboardType == SettingsStore.KEYBOARD_14) {
                grid = MsimeEngine.GRID_FOURTEEN_KEY
            } else if (keyboardType == SettingsStore.KEYBOARD_18) {
                grid = MsimeEngine.GRID_EIGHTEEN_KEY
            }
        }
        applyWubi(engine)
        applyMixing(engine)
        engine.setScheme(scheme)
        engine.setGrid(grid)
        engine.setFuzzy(settings.fuzzyRules())
        engine.setOption(
            MsimeEngine.OPT_JIANPIN,
            settings.getBool(SettingKeys.AndroidJianpin.STORAGE, SettingKeys.AndroidJianpin.DEFAULT)
        )
        engine.setOption(
            MsimeEngine.OPT_SENTENCE,
            settings.getBool(
                SettingKeys.AssociationSentenceWordlattice.STORAGE,
                SettingKeys.AssociationSentenceWordlattice.DEFAULT
            )
        )
        engine.setOption(
            MsimeEngine.OPT_PREFIX_COMPLETION,
            settings.getBool(
                SettingKeys.AssociationPrefixCompletion.STORAGE,
                SettingKeys.AssociationPrefixCompletion.DEFAULT
            )
        )
        engine.setOption(
            MsimeEngine.OPT_ENGLISH_MIX,
            settings.getBool(SettingKeys.GeneralCnEnMixedInput.STORAGE, SettingKeys.GeneralCnEnMixedInput.DEFAULT)
        )
        engine.setOption(
            MsimeEngine.OPT_MIXED_EMOJI,
            settings.getBool(SettingKeys.GeneralEmojiMixedInput.STORAGE, SettingKeys.GeneralEmojiMixedInput.DEFAULT)
        )
        engine.setOption(
            MsimeEngine.OPT_MIXED_KAOMOJI,
            settings.getBool(SettingKeys.GeneralKaomojiMixedInput.STORAGE, SettingKeys.GeneralKaomojiMixedInput.DEFAULT)
        )
        engine.setOption(
            MsimeEngine.OPT_MIXED_DATE_TIME,
            settings.getBool(
                SettingKeys.UtilityDateTimeCandidates.STORAGE,
                SettingKeys.UtilityDateTimeCandidates.DEFAULT
            )
        )
        engine.setOption(MsimeEngine.OPT_MIXED_QUICK_PHRASE, settings.quickPhraseEnabled())
        setFlag(
            engine,
            SettingKeys.UtilityRMode.KEY,
            settings.getBool(SettingKeys.UtilityRMode.STORAGE, SettingKeys.UtilityRMode.DEFAULT)
        )
        setFlag(
            engine,
            SettingKeys.InputEnterLearnsEnglishWord.KEY,
            settings.getBool(
                SettingKeys.InputEnterLearnsEnglishWord.STORAGE,
                SettingKeys.InputEnterLearnsEnglishWord.DEFAULT
            )
        )
        engine.setOption(
            MsimeEngine.OPT_V_MODE,
            settings.getBool(SettingKeys.UtilityVMode.STORAGE, SettingKeys.UtilityVMode.DEFAULT)
        )
        applyModeSwitches(engine)
        engine.setOption(
            MsimeEngine.OPT_CHINESE_PUNCTUATION,
            settings.getBool(
                SettingKeys.AndroidChinesePunctuation.STORAGE,
                SettingKeys.AndroidChinesePunctuation.DEFAULT
            )
        )
        engine.setOption(
            MsimeEngine.OPT_FULL_WIDTH,
            settings.getBool(SettingKeys.AndroidFullWidth.STORAGE, SettingKeys.AndroidFullWidth.DEFAULT)
        )
        engine.setOption(
            MsimeEngine.OPT_TRADITIONAL,
            settings.getBool(SettingKeys.InputCharacterSet.STORAGE, SettingKeys.InputCharacterSet.DEFAULT)
        )
        engine.setOption(
            MsimeEngine.OPT_PAIRED_PUNCTUATION,
            settings.getBool(SettingKeys.InputPairedPunctuation.STORAGE, SettingKeys.InputPairedPunctuation.DEFAULT)
        )
        engine.setOption(
            MsimeEngine.OPT_UPPERCASE_LITERAL,
            settings.getBool(SettingKeys.AndroidUppercaseLiteral.STORAGE, SettingKeys.AndroidUppercaseLiteral.DEFAULT)
        )
        engine.setOption(
            MsimeEngine.OPT_NINE_KEY_ENGLISH,
            settings.getBool(SettingKeys.AndroidNineKeyEnglish.STORAGE, SettingKeys.AndroidNineKeyEnglish.DEFAULT)
        )
        val helpcode = settings.getInt(
            SettingKeys.AndroidHelpcodeScheme.STORAGE,
            SettingKeys.AndroidHelpcodeScheme.DEFAULT
        )
        engine.setOption(MsimeEngine.OPT_HELPCODE, helpcode != 0)
        if (helpcode != loadedHelpcode) {
            if (helpcode == 0) {
                engine.setHelpcode("")
            } else {
                val files = arrayOf(
                    "",
                    "ziranma.txt",
                    "xiaohe.txt",
                    "lantian.txt",
                    "shouyou2_0.txt",
                    "shouyouplus.txt",
                    "jiajia.txt"
                )
                val index = minOf(helpcode, files.size - 1)
                val path = File(File(context.filesDir, "helpcode"), files[index]).absolutePath
                engine.setHelpcode(path)
            }
            loadedHelpcode = helpcode
        }
    }

    private fun applyModeSwitches(engine: MsimeEngine) {
        setFlag(
            engine,
            SettingKeys.UtilityDateTimeMode.KEY,
            settings.getBool(SettingKeys.UtilityDateTimeMode.STORAGE, SettingKeys.UtilityDateTimeMode.DEFAULT)
        )
        setFlag(
            engine,
            SettingKeys.UtilityEmojiMode.KEY,
            settings.getBool(SettingKeys.UtilityEmojiMode.STORAGE, SettingKeys.UtilityEmojiMode.DEFAULT)
        )
        setFlag(
            engine,
            SettingKeys.UtilityJianpinMode.KEY,
            settings.getBool(SettingKeys.UtilityJianpinMode.STORAGE, SettingKeys.UtilityJianpinMode.DEFAULT)
        )
        setFlag(
            engine,
            SettingKeys.UtilityKaomojiMode.KEY,
            settings.getBool(SettingKeys.UtilityKaomojiMode.STORAGE, SettingKeys.UtilityKaomojiMode.DEFAULT)
        )
        setFlag(
            engine,
            SettingKeys.UtilityRadicalMode.KEY,
            settings.getBool(SettingKeys.UtilityRadicalMode.STORAGE, SettingKeys.UtilityRadicalMode.DEFAULT)
        )
        setFlag(
            engine,
            SettingKeys.UtilitySymbolMode.KEY,
            settings.getBool(SettingKeys.UtilitySymbolMode.STORAGE, SettingKeys.UtilitySymbolMode.DEFAULT)
        )
        setFlag(
            engine,
            SettingKeys.UtilityYMode.KEY,
            settings.getBool(SettingKeys.UtilityYMode.STORAGE, SettingKeys.UtilityYMode.DEFAULT)
        )
    }

    fun applyEditor(engine: MsimeEngine?, privacy: PrivacyGate, inputType: Int) {
        if (engine == null) return
        engine.setOption(
            MsimeEngine.OPT_LEARNING,
            privacy.allowsLearning(
                settings.getBool(SettingKeys.AndroidLearning.STORAGE, SettingKeys.AndroidLearning.DEFAULT)
            )
        )
        setFlag(
            engine,
            SettingKeys.InputEnglishCommitWithSpace.KEY,
            !EditorTraits.isAddress(inputType) && settings.getBool(
                SettingKeys.InputEnglishCommitWithSpace.STORAGE,
                SettingKeys.InputEnglishCommitWithSpace.DEFAULT
            )
        )
    }

    private fun applyWubi(engine: MsimeEngine) {
        setFlag(
            engine,
            SettingKeys.InputWubiMixedPinyin.KEY,
            settings.getBool(SettingKeys.InputWubiMixedPinyin.STORAGE, SettingKeys.InputWubiMixedPinyin.DEFAULT)
        )
        setFlag(
            engine,
            SettingKeys.InputWubiCodeHint.KEY,
            settings.getBool(SettingKeys.InputWubiCodeHint.STORAGE, SettingKeys.InputWubiCodeHint.DEFAULT)
        )
        setFlag(
            engine,
            SettingKeys.InputWubiFourCodeAutoCommit.KEY,
            settings.getBool(
                SettingKeys.InputWubiFourCodeAutoCommit.STORAGE,
                SettingKeys.InputWubiFourCodeAutoCommit.DEFAULT
            )
        )
        setFlag(
            engine,
            SettingKeys.InputWubiFifthCodeTopCommit.KEY,
            settings.getBool(
                SettingKeys.InputWubiFifthCodeTopCommit.STORAGE,
                SettingKeys.InputWubiFifthCodeTopCommit.DEFAULT
            )
        )
        val zMode = SettingKeys.InputWubiZMode.read(
            settings.getString(SettingKeys.InputWubiZMode.STORAGE, SettingKeys.InputWubiZMode.DEFAULT)
        )
        engine.setOptionByKey(SettingKeys.InputWubiZMode.KEY, SettingKeys.InputWubiZMode.VALUES.indexOf(zMode))
    }

    private fun applyMixing(engine: MsimeEngine) {
        setFlag(
            engine,
            SettingKeys.UtilityMixedCandidates.KEY,
            settings.getBool(SettingKeys.UtilityMixedCandidates.STORAGE, SettingKeys.UtilityMixedCandidates.DEFAULT)
        )
        val minChars = SettingKeys.GeneralCnEnMixedInputMinChars
        engine.setOptionByKey(minChars.KEY, settings.getInt(minChars.STORAGE, minChars.DEFAULT))
        val firstPage = SettingKeys.GeneralCnEnMixedInputFirstPageCount
        engine.setOptionByKey(firstPage.KEY, settings.getInt(firstPage.STORAGE, firstPage.DEFAULT))
    }

    private fun setFlag(engine: MsimeEngine, key: String, enabled: Boolean) {
        engine.setOptionByKey(key, if (enabled) 1 else 0)
    }

    companion object {
        fun fullKeyboardScheme(settings: SettingsStore): Int = when (settings.chineseScheme()) {
            SettingsStore.SCHEME_SHUANGPIN -> MsimeEngine.SCHEME_SHUANGPIN
            SettingsStore.SCHEME_WUBI -> MsimeEngine.SCHEME_WUBI
            SettingsStore.SCHEME_ZHUYIN -> MsimeEngine.SCHEME_ZHUYIN
            else -> MsimeEngine.SCHEME_QUANPIN
        }
    }
}

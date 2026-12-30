/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import android.os.Handler
import android.os.Looper
import app.msime.android.core.AssetInstaller
import app.msime.android.core.MsimeEngine
import app.msime.android.data.BundledDictionaries
import app.msime.android.data.WubiTables
import app.msime.android.engine.EngineScheme
import app.msime.android.engine.loadConversionTables
import app.msime.android.engine.loadShuangpinLayout
import app.msime.android.engine.loadsCodeTable
import app.msime.android.engine.setPackPhrases
import app.msime.android.engine.setQuanpinHelpcode
import app.msime.android.engine.setRegion
import app.msime.android.engine.setShuangpinHelpcode
import app.msime.android.packs.PackContent
import app.msime.android.packs.PackKind
import app.msime.android.packs.PackStore
import app.msime.android.privacy.RecordPermit
import app.msime.android.settings.EngineSettings
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.read
import java.util.Locale

class EngineConfigurator(
    private val context: Context,
    private val settings: SettingsStore,
    private val beforeSchemeSwitch: () -> Unit = {},
    private val onConversionReady: () -> Unit
) : KeyboardFeature {
    private var appliedScheme: Pair<EngineScheme, Int>? = null
    private var loadedWubi: Triple<String, Long, Long>? = null
    var missingWubiTable: Int? = null
        private set
    private var conversionRequested = false
    private var loadedTables: List<Triple<String, Long, Long>>? = null
    private var loadedLayout: Pair<String, String?>? = null
    private val packs by lazy { PackStore.at(context.filesDir) }
    private val phraseTables = Reread({ packs.stamp(PackKind.PHRASE_TABLE) }) { packPhraseLines(packs) }
    private var heldPhrases: Pair<MsimeEngine, String>? = null

    private fun loadConversionTables(engine: MsimeEngine) {
        if (conversionRequested) return
        conversionRequested = true
        val main = Handler(Looper.getMainLooper())
        Thread({
            engine.loadConversionTables(AssetInstaller.conversionDir(context).absolutePath)
            main.post(onConversionReady)
        }, "msime-conversion").start()
    }

    private fun wubiLoaded(engine: MsimeEngine, version: Int): Boolean = try {
        BundledDictionaries.loadWubi(engine, context, version)
    } catch (e: IllegalStateException) {
        false
    }

    private fun chosenWubiVersion(): Int = BundledDictionaries.wubiVersion(settings.read(SettingKeys.InputWubiSchema))

    private fun typePinyinMeanwhile(engine: MsimeEngine) {
        engine.setOptionByKey(SettingKeys.InputWubiMixedPinyin.KEY, 1)
    }

    private fun loadChosenWubi(engine: MsimeEngine) {
        val version = chosenWubiVersion()
        val table = BundledDictionaries.wubi(context, version)
        val wanted = Triple(table.path, table.lastModified(), table.length())
        if (wanted == loadedWubi) return
        val expected = WubiTables(context.filesDir).expected(version)
        if (wubiLoaded(engine, version) || !expected) loadedWubi = wanted
    }

    fun forgetLoaded() {
        loadedWubi = null
        conversionRequested = false
        loadedTables = null
        loadedLayout = null
        packReader.execute { phraseTables.forget() }
    }

    fun apply(engine: MsimeEngine, keyboardType: Int) {
        engine.setRegion(Locale.getDefault().country)
        loadConversionTables(engine)
        val scheme: EngineScheme
        var grid = MsimeEngine.GRID_NINE_KEY
        if (keyboardType == SettingsStore.KEYBOARD_26) {
            scheme = fullKeyboardScheme(settings)
            if (scheme.loadsCodeTable) loadChosenWubi(engine)
        } else {
            scheme = EngineScheme.NINE_KEY
            if (keyboardType == SettingsStore.KEYBOARD_14) {
                grid = MsimeEngine.GRID_FOURTEEN_KEY
            } else if (keyboardType == SettingsStore.KEYBOARD_18) {
                grid = MsimeEngine.GRID_EIGHTEEN_KEY
            }
        }
        val chosen = scheme to grid
        if (appliedScheme.let { it != null && it != chosen }) beforeSchemeSwitch()
        appliedScheme = chosen
        engine.setScheme(scheme)
        engine.setGrid(grid)
        applyStored(engine)
        applySchemeSettings(engine)
        missingWubiTable =
            chosenWubiVersion().takeIf { scheme.loadsCodeTable && !WubiTables(context.filesDir).available(it) }
        if (missingWubiTable != null) typePinyinMeanwhile(engine)
        applyPackPhrases(engine)
    }

    private fun applyPackPhrases(engine: MsimeEngine) {
        readPacks(phraseTables::changed) { lines ->
            if (lines == null) return@readPacks
            heldPhrases = engine to lines
            handOverPhrases()
        }
    }

    override fun viewUpdated() = handOverPhrases()

    private fun handOverPhrases() {
        val (engine, lines) = heldPhrases ?: return
        if (!engine.closed && engine.composing()) return
        heldPhrases = null
        if (!engine.closed) engine.setPackPhrases(lines)
    }

    fun applyEditor(engine: MsimeEngine?, permit: RecordPermit?, inputType: Int) {
        if (engine == null) return
        engine.allowLearning(permit, settings.read(SettingKeys.AndroidLearning))
        engine.setOptionByKey(
            SettingKeys.InputEnglishCommitWithSpace.KEY,
            if (!EditorTraits.isAddress(inputType) &&
                settings.read(SettingKeys.InputEnglishCommitWithSpace)
            ) {
                1
            } else {
                0
            }
        )
    }

    private fun applyStored(engine: MsimeEngine) {
        val stored = settings.raw().all
        for (setting in EngineSettings.all) {
            if (setting.key == SettingKeys.AndroidLearning.KEY) continue
            when (val value = setting.read(stored[setting.storage])) {
                is Int -> engine.setOptionByKey(setting.key, value)
                else -> engine.setOptionText(setting.key, value as String)
            }
        }
    }

    private fun applySchemeSettings(engine: MsimeEngine) {
        val wanted = SchemeSettings.read(settings.raw(), context.filesDir)
        val tables = wanted.tableVersions
        if (tables != loadedTables) {
            engine.setQuanpinHelpcode(wanted.quanpinTable)
            engine.setShuangpinHelpcode(wanted.shuangpinTable)
            loadedTables = tables
        }
        val layout = wanted.layoutId to wanted.layout
        if (layout != loadedLayout) {
            wanted.layout?.let { engine.loadShuangpinLayout(wanted.layoutId, it) }
            loadedLayout = layout
        }
        engine.setOptionText(SettingKeys.AndroidShuangpinCustom.KEY, wanted.layoutId)
    }

    companion object {
        fun fullKeyboardScheme(settings: SettingsStore): EngineScheme =
            settings.chosenScheme()?.engine ?: EngineScheme.QUANPIN
    }
}

private fun packPhraseLines(packs: PackStore): String = packs.enabled(PackKind.PHRASE_TABLE)
    .flatMap { (it.content as? PackContent.PhraseList)?.phrases.orEmpty() }
    .joinToString("") { "${it.code}\t${it.text}\t${it.position ?: 0}\n" }

fun MsimeEngine.writeTraditional(on: Boolean) = setOption(MsimeEngine.OPT_TRADITIONAL, on)

fun MsimeEngine.writeFullWidth(on: Boolean) = setOption(MsimeEngine.OPT_FULL_WIDTH, on)

fun MsimeEngine.writeChinesePunctuation(on: Boolean) = setOption(MsimeEngine.OPT_CHINESE_PUNCTUATION, on)

fun MsimeEngine.writePunctuationAssist(smart: Boolean, paired: Boolean) {
    setOptionByKey(SettingKeys.InputSmartPunctuation.KEY, if (smart) 1 else 0)
    setOptionByKey(SettingKeys.InputPairedPunctuation.KEY, if (paired) 1 else 0)
}

fun MsimeEngine.writeMode(mode: Int) = setMode(mode)

fun MsimeEngine.writeScheme(scheme: EngineScheme) = setScheme(scheme)

fun MsimeEngine.allowLearning(permit: RecordPermit?, wanted: Boolean) =
    setOption(MsimeEngine.OPT_LEARNING, permit?.current == true && wanted)

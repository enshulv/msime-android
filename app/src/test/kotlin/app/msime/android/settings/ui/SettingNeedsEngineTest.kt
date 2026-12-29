/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings.ui

import android.text.InputType
import app.msime.android.core.AssetInstaller
import app.msime.android.core.MsimeEngine
import app.msime.android.data.BundledDictionaries
import app.msime.android.ime.EngineConfigurator
import app.msime.android.settings.SettingCatalog
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.permit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingNeedsEngineTest {
    private val context get() = RuntimeEnvironment.getApplication()

    private val entries = SettingCatalog.entries.associateBy { it.key }

    private fun store(values: Map<String, Any>) {
        val editor = SettingsStore(context).raw().edit().clear()
        for ((key, value) in values) {
            val storage = entries.getValue(key).storage
            when (value) {
                is Boolean -> editor.putBoolean(storage, value)
                is Int -> editor.putInt(storage, value)
                else -> editor.putString(storage, value as String)
            }
        }
        editor.commit()
    }

    private fun <T> typed(values: Map<String, Any>, scenario: (MsimeEngine) -> T): T {
        store(values)
        AssetInstaller.installIfNeeded(context)
        AssetInstaller.userDataDir(context).deleteRecursively()
        AssetInstaller.userDataDir(context).mkdirs()
        val configurator = EngineConfigurator(context, SettingsStore(context)) {}
        return MsimeEngine().use { engine ->
            BundledDictionaries.open(engine, context)
            configurator.apply(engine, SettingsStore.KEYBOARD_26)
            configurator.applyEditor(engine, permit, InputType.TYPE_CLASS_TEXT)
            scenario(engine)
        }
    }

    private fun MsimeEngine.type(keys: String): List<String> {
        newInput()
        val committed = keys.map { inputLetter(it).commit }.joinToString("")
        return listOf(committed, raw()) + candidates().map { "${it.text} ${it.annotation}" }
    }

    private fun MsimeEngine.pickThirdThenRetype(keys: String): List<String> {
        type(keys)
        select(2)
        return type(keys)
    }

    private fun assertReadAsDeclared(
        dependent: String,
        off: Map<String, Any>,
        on: Map<String, Any>,
        values: Pair<Any, Any>,
        scenario: (MsimeEngine) -> List<String>
    ) {
        for ((state, matters) in listOf(off to false, on to true)) {
            val first = typed(state + (dependent to values.first), scenario)
            val second = typed(state + (dependent to values.second), scenario)
            store(state)
            val entry = entries.getValue(dependent)
            assertEquals("$dependent $state", !matters, Prerequisites(context).of(entry).blocked)
            if (matters) {
                assertNotEquals("$dependent $state", first, second)
            } else {
                assertEquals("$dependent $state", first, second)
            }
        }
    }

    private val wubi = SettingKeys.InputSchema.KEY to 2

    private val mixedPinyin = SettingKeys.InputWubiMixedPinyin.KEY

    @Test
    fun theCodeHintIsReadOnlyWhilePinyinIsMixedIn() = assertReadAsDeclared(
        SettingKeys.InputWubiCodeHint.KEY,
        mapOf(wubi, mixedPinyin to false),
        mapOf(wubi, mixedPinyin to true),
        false to true
    ) { it.type("ni") }

    @Test
    fun theFifthCodeSwitchIsReadOnlyWhilePinyinIsMixedIn() = assertReadAsDeclared(
        SettingKeys.InputWubiFifthCodeTopCommit.KEY,
        mapOf(wubi, mixedPinyin to false),
        mapOf(wubi, mixedPinyin to true),
        false to true
    ) { it.type("aaaaa") }

    @Test
    fun quanpinHelpcodesAreShownOnlyWhileThatHelpcodeIsOn() = assertReadAsDeclared(
        SettingKeys.HelpcodeShowQpHelpcodeInCandidateWindow.KEY,
        emptyMap(),
        mapOf(SettingKeys.HelpcodeQuanpinHelpcode.KEY to true),
        false to true
    ) { it.type("ni") }

    @Test
    fun shuangpinHelpcodesAreShownOnlyWhileOneOfThemIsOn() = assertReadAsDeclared(
        SettingKeys.HelpcodeShowSpHelpcodeInCandidateWindow.KEY,
        mapOf(SettingKeys.InputSchema.KEY to 1),
        mapOf(SettingKeys.InputSchema.KEY to 1, SettingKeys.HelpcodeShuangpinHelpcode.KEY to true),
        false to true
    ) { it.type("ni") }

    @Test
    fun englishIsMixedInOnlyWhileMixingIsOn() = assertReadAsDeclared(
        SettingKeys.GeneralCnEnMixedInput.KEY,
        mapOf(SettingKeys.UtilityMixedCandidates.KEY to false),
        emptyMap(),
        false to true
    ) { it.type("hello") }

    @Test
    fun theWubiRankingModeIsReadOnlyWhileLearning() = assertReadAsDeclared(
        SettingKeys.FrequencyAdjustmentWubiMode.KEY,
        mapOf(wubi, SettingKeys.AndroidLearning.KEY to false),
        mapOf(wubi),
        0 to 1
    ) { it.pickThirdThenRetype("aaaa") }

    private fun nineKeyRanks(state: Map<String, Any>): List<List<String>> {
        store(emptyMap())
        AssetInstaller.installIfNeeded(context)
        AssetInstaller.userDataDir(context).deleteRecursively()
        AssetInstaller.userDataDir(context).mkdirs()
        val configurator = EngineConfigurator(context, SettingsStore(context)) {}
        return MsimeEngine().use { engine ->
            BundledDictionaries.open(engine, context)
            fun typed(): List<String> {
                configurator.apply(engine, SettingsStore.KEYBOARD_9)
                configurator.applyEditor(engine, permit, InputType.TYPE_CLASS_TEXT)
                engine.newInput()
                "64".forEach { engine.inputDigit(it) }
                return engine.candidates().map { it.text }
            }
            val before = typed()
            engine.select(before.indexOf(before.drop(8).first { it.length == 2 }))
            listOf(1, 3).map { count ->
                store(state + (SettingKeys.FrequencyAdjustmentTriggerCount.KEY to count))
                typed()
            }
        }
    }

    @Test
    fun theTriggerCountStillRanksNineKeysWithLearningOff() {
        val entry = entries.getValue(SettingKeys.FrequencyAdjustmentTriggerCount.KEY)

        val (once, thrice) = nineKeyRanks(mapOf(SettingKeys.AndroidLearning.KEY to false))

        assertNotEquals(once, thrice)
        assertEquals(false, Prerequisites(context).of(entry).blocked)
    }

    @Test
    fun theTriggerCountRanksNothingOnNineKeysWithEveryModeOff() {
        val entry = entries.getValue(SettingKeys.FrequencyAdjustmentTriggerCount.KEY)

        val (once, thrice) = nineKeyRanks(
            mapOf(
                SettingKeys.FrequencyAdjustmentMode.KEY to 0,
                SettingKeys.FrequencyAdjustmentWubiMode.KEY to 0,
                SettingKeys.FrequencyAdjustmentJapaneseMode.KEY to 0
            )
        )

        assertEquals(once, thrice)
        assertEquals(true, Prerequisites(context).of(entry).blocked)
    }
}

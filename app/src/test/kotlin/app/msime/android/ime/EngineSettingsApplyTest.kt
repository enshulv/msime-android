/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import app.msime.android.core.MsimeEngine
import app.msime.android.settings.EngineSetting
import app.msime.android.settings.EngineSettings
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
class EngineSettingsApplyTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    private fun read(engine: MsimeEngine, setting: EngineSetting): Any? =
        engine.getOptionByKey(setting.key) ?: engine.getOptionText(setting.key)

    private fun changed(setting: EngineSetting): List<Any> = when (val value = setting.read(null)) {
        is Int -> listOf(if (value == 0) 1 else value - 1, value + 1)
        else -> listOf("custom/changed")
    }

    private fun store(settings: SettingsStore, setting: EngineSetting, wanted: Any): Boolean {
        val candidates = listOf<Any>(wanted == 1, wanted) + setting.choices
        val raw = candidates.firstOrNull { setting.read(it) == wanted } ?: return false
        val editor = settings.raw().edit()
        when (raw) {
            is Boolean -> editor.putBoolean(setting.storage, raw)
            is Int -> editor.putInt(setting.storage, raw)
            else -> editor.putString(setting.storage, raw as String)
        }
        editor.commit()
        return true
    }

    @Test
    fun theEngineLearnsOnlyWithAPermitAndTheSettingOn() {
        MsimeEngine().use { engine ->
            engine.allowLearning(permit, true)
            assertEquals(true, engine.getOption(MsimeEngine.OPT_LEARNING))
            engine.allowLearning(null, true)
            assertEquals(false, engine.getOption(MsimeEngine.OPT_LEARNING))
            engine.allowLearning(permit, false)
            assertEquals(false, engine.getOption(MsimeEngine.OPT_LEARNING))
        }
    }

    @Test
    fun applyingSettingsInAFieldWithoutAPermitLeavesLearningOff() {
        val configurator = EngineConfigurator(context, SettingsStore(context)) {}
        MsimeEngine().use { engine ->
            configurator.apply(engine, SettingsStore.KEYBOARD_26)
            configurator.applyEditor(engine, null, 0)
            assertEquals(false, engine.getOption(MsimeEngine.OPT_LEARNING))
            configurator.applyEditor(engine, permit, 0)
            assertEquals(true, engine.getOption(MsimeEngine.OPT_LEARNING))
        }
    }

    @Test
    fun changingTheStoredValueOfAnyEngineSettingChangesWhatTheEngineReads() {
        val settings = SettingsStore(context)
        val configurator = EngineConfigurator(context, settings) {}
        MsimeEngine().use { engine ->
            for (setting in EngineSettings.all) {
                settings.raw().edit().clear().commit()
                configurator.apply(engine, SettingsStore.KEYBOARD_26)
                val before = read(engine, setting)
                val applied = changed(setting).any { wanted ->
                    if (!store(settings, setting, wanted)) return@any false
                    configurator.apply(engine, SettingsStore.KEYBOARD_26)
                    read(engine, setting) == wanted
                }
                assertEquals(setting.key, true, applied)
                assertNotEquals(setting.key, before, read(engine, setting))
            }
        }
    }
}

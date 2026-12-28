/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.os.Looper
import android.text.InputType
import android.view.inputmethod.EditorInfo
import app.msime.android.core.AssetInstaller
import app.msime.android.ime.Surface
import app.msime.android.keyboard.KeyAction
import app.msime.android.settings.ChineseScheme
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StopWhileShownTest {
    private class Layout(val name: String, val choose: () -> Unit, val compose: ServiceHarness.() -> Unit)

    private fun keyboard(type: Int) =
        settingsPreferences().edit().clear().putInt(SettingKeys.AndroidKeyboardType.STORAGE, type).commit()

    private val layouts = listOf(
        Layout("nine", { keyboard(SettingsStore.KEYBOARD_9) }) {
            press(KeyAction.Digit('6'))
            press(KeyAction.Digit('4'))
        },
        Layout("fourteen", { keyboard(SettingsStore.KEYBOARD_14) }) {
            press(KeyAction.Group("bn"))
            press(KeyAction.Group("ui"))
        },
        Layout("eighteen", { keyboard(SettingsStore.KEYBOARD_18) }) {
            press(KeyAction.Group("bn"))
            press(KeyAction.Group("io"))
        },
        Layout("zhuyin", {
            settingsPreferences().edit().clear().putInt("chinese_scheme", ChineseScheme.ZHUYIN.stored).commit()
        }) {
            press(KeyAction.Zhuyin('s'))
            press(KeyAction.Zhuyin('u'))
        },
        Layout("full", { keyboard(SettingsStore.KEYBOARD_26) }) { type("ni") }
    )

    private fun textField() = EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT }

    private fun stoppedWhile(state: String, reach: (Layout, ServiceHarness) -> Unit) {
        val failures = layouts.mapNotNull { layout ->
            layout.choose()
            val harness = ServiceHarness()
            reach(layout, harness)
            val shown = harness.screen
            harness.edits.clear()
            val failure = runCatching {
                harness.stop()
                shadowOf(Looper.getMainLooper()).idle()
            }.exceptionOrNull()
            harness.retire()
            when {
                failure != null -> "${layout.name} $state: $failure"
                harness.committed.isNotEmpty() -> "${layout.name} $state: committed ${harness.committed}"
                harness.screen != shown -> "${layout.name} $state: screen $shown -> ${harness.screen}"
                else -> null
            }
        }
        assertEquals(emptyList<String>(), failures)
    }

    @Test
    fun stoppedWhileShownAndIdle() = stoppedWhile("idle") { _, _ -> }

    @Test
    fun stoppedWhileComposing() = stoppedWhile("composing") { layout, harness -> layout.compose(harness) }

    @Test
    fun stoppedWithAPanelOpen() = stoppedWhile("panel") { _, harness ->
        harness.openSurface(Surface.Custom(harness.unified))
    }

    @Test
    fun stoppedWithTheMenuOpen() = stoppedWhile("menu") { _, harness -> harness.openMenuPanel() }

    @Test
    fun stoppedWithTheCandidatesExpanded() = stoppedWhile("expanded") { layout, harness ->
        layout.compose(harness)
        harness.keys.onExpand()
    }

    @Test
    fun stoppedWhileTheDictionariesAreStillLoading() {
        val failures = layouts.mapNotNull { layout ->
            layout.choose()
            synchronized(AssetInstaller) {
                val harness = ServiceHarness(awaitLoad = false)
                runCatching {
                    harness.stop()
                    shadowOf(Looper.getMainLooper()).idle()
                }.exceptionOrNull()?.let { "${layout.name} loading: $it" }.also { harness.retire() }
            }
        }
        assertEquals(emptyList<String>(), failures)
    }

    @Test
    fun aViewStartedOrTrimmedAfterTheServiceStoppedDoesNothing() {
        val failures = layouts.flatMap { layout ->
            val late: List<Pair<String, ServiceHarness.() -> Unit>> = listOf(
                "start view" to { service.onStartInputView(textField(), false) },
                "finish view" to { service.onFinishInputView(false) },
                "trim memory" to { service.onTrimMemory(80) },
                "key" to { layout.compose(this) }
            )
            late.mapNotNull { (name, call) ->
                layout.choose()
                val harness = ServiceHarness()
                layout.compose(harness)
                harness.stop()
                val failure = runCatching {
                    harness.call()
                    shadowOf(Looper.getMainLooper()).idle()
                }.exceptionOrNull()
                harness.retire()
                failure?.let { "${layout.name} $name: $it" }
            }
        }
        assertEquals(emptyList<String>(), failures)
    }

    @Test
    fun aDiscardedSpellingStaysOnSwitchingAwayBecauseTheConnectionIsAlreadyGone() {
        keyboard(SettingsStore.KEYBOARD_26)
        settingsPreferences().edit().putBoolean(SettingKeys.InputDiscardSpellingOnBlur.STORAGE, true).commit()
        val harness = ServiceHarness()
        harness.type("ni")
        assertEquals("ni", harness.screen)
        harness.stop()
        harness.retire()
        assertEquals("ni", harness.screen)
    }

    @Test
    fun aGridKeyboardLeavesItsReadingWithoutSyllableSeparators() {
        val spellings = layouts.filter { it.name in setOf("nine", "fourteen", "eighteen") }.map { layout ->
            layout.choose()
            settingsPreferences().edit().putString("appearance.field_preedit_style", "raw").commit()
            val harness = ServiceHarness()
            layout.compose(harness)
            val more = when (layout.name) {
                "nine" -> "426".map { KeyAction.Digit(it) }
                "fourteen" -> listOf("gh", "as", "op").map { KeyAction.Group(it) }
                else -> listOf("h", "a", "io").map { KeyAction.Group(it) }
            }
            more.forEach { harness.press(it) }
            val reading = harness.engine.preedit()
            val shown = harness.screen
            harness.stop()
            harness.retire()
            listOf(layout.name, "'" in reading, "'" in shown, harness.screen == shown)
        }
        assertEquals(
            listOf("nine", "fourteen", "eighteen").map { listOf(it, true, false, true) },
            spellings
        )
    }

    @Test
    fun aWordLearnedBeforeStoppingWhileComposingIsStillThere() {
        keyboard(SettingsStore.KEYBOARD_26)
        val first = ServiceHarness()
        first.type("gongshi")
        val offered = first.engine.candidates().map { it.text }
        val picked = offered[3]
        first.keys.onCandidateSelected(3)
        first.type("gong")
        first.stop()
        first.retire()
        val second = ServiceHarness()
        second.type("gongshi")
        val again = second.engine.candidates().map { it.text }
        assertTrue("$picked $offered -> $again", again.indexOf(picked) in 0..2)
    }
}

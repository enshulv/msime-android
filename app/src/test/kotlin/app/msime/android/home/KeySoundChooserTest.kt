/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.content.Intent
import android.view.View
import android.widget.TextView
import app.msime.android.packs.PackKind
import app.msime.android.packs.PackStore
import app.msime.android.packs.manifest
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingPage
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.SettingsStore
import com.google.android.material.chip.Chip
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val MUTED_NOTE = "打开按键音效后，打字时才会响"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class KeySoundChooserTest {
    private val application get() = RuntimeEnvironment.getApplication()
    private val store get() = PackStore.at(application.filesDir)

    private fun soundMode(mode: Int) = SettingsStore(application).setInt(SettingKeys.AndroidSoundMode.STORAGE, mode)

    private fun keyboardPage(): SettingsActivity = Robolectric.buildActivity(
        SettingsActivity::class.java,
        Intent().putExtra(SettingsActivity.EXTRA_PAGE, SettingPage.KEYBOARD.name)
    ).setup().get()

    @Test
    fun theToneIsChosenUnderTheSoundSwitch() {
        soundMode(SettingsStore.FEEDBACK_ENABLED)
        val page = keyboardPage()
        val texts = page.screen()
        assertTrue(texts.toString(), texts.indexOf("按键音效") < texts.indexOf("按键音色"))
        assertTrue(texts.toString(), texts.indexOf("按键音色") < texts.indexOf("按键气泡"))

        page.tap("打字机")
        assertEquals("msime-typewriter", store.chosenSound())

        page.tap("系统按键音")
        assertNull(store.chosenSound())
    }

    @Test
    fun withSoundOffTheTonesAreStillChosenAndTheSwitchStaysOff() {
        soundMode(SettingsStore.FEEDBACK_DISABLED)
        val page = keyboardPage()
        assertTrue(page.screen().toString(), MUTED_NOTE in page.screen())

        page.tap("木鱼")

        assertEquals("msime-woodblock", store.chosenSound())
        assertEquals(SettingsStore.FEEDBACK_DISABLED, SettingsStore(application).soundMode())
    }

    @Test
    fun withSoundOnThereIsNothingToSayAboutTurningItOn() {
        soundMode(SettingsStore.FEEDBACK_ENABLED)
        assertTrue(MUTED_NOTE !in keyboardPage().screen())
    }

    @Test
    fun theTonesLineUpWithTheOtherRows() {
        soundMode(SettingsStore.FEEDBACK_ENABLED)
        val page = keyboardPage()
        fun left(text: String): Int {
            val found = ArrayList<View>()
            page.window.decorView.findViewsWithText(found, text, View.FIND_VIEWS_WITH_TEXT)
            val spot = IntArray(2)
            return found.first { it is TextView && it.text.toString() == text }.run {
                getLocationInWindow(spot)
                spot[0] + if (this is Chip) 0 else paddingLeft
            }
        }
        assertEquals(left("按键音效"), left("按键音色"))
        assertEquals(left("按键音效"), left("系统按键音"))
    }

    @Test
    fun aStoredChoiceAndAnImportedPackAreOffered() {
        val directory = File(application.filesDir, "packs/sound/mine").apply { mkdirs() }
        File(directory, "plugin.toml")
            .writeText(manifest("sound", "mine", "[sounds]\ndefault = \"key.wav\"", "我的声音"))
        File(directory, "key.wav").writeBytes(app.msime.android.packs.wave())
        store.setEnabled(PackKind.SOUND, "msime-bubble", true)
        val page = keyboardPage()

        assertEquals("msime-bubble", store.chosenSound())
        page.tap("我的声音")

        assertEquals("mine", store.chosenSound())
    }
}

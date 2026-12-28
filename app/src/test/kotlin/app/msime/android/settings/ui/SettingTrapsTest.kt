/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings.ui

import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.TextView
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class SettingTrapsTest {
    private val app get() = RuntimeEnvironment.getApplication()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun screen(page: String, advanced: Boolean = false): View {
        val intent = Intent(app, SettingsActivity::class.java)
            .putExtra(SettingsActivity.EXTRA_PAGE, page)
            .putExtra(SettingsActivity.EXTRA_ADVANCED, advanced)
        val screen = Robolectric.buildActivity(SettingsActivity::class.java, intent).setup().get()
        idle()
        return screen.window.decorView
    }

    private fun tree(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(tree(view.getChildAt(i)))
    }

    private fun rowTitled(root: View, title: String): View {
        val shown = tree(root).filterIsInstance<TextView>().first { it.text.toString() == title }
        return generateSequence<View>(shown) { it.parent as? View }.first { it.hasOnClickListeners() }
    }

    @Test
    fun theLastTrailingLeadKeyCannotBeSwitchedOff() {
        val semicolon = SettingKeys.HelpcodeShuangpinHelpcodeTriggerSemicolon
        val store = SettingsStore(app)
        store.setBool(SettingKeys.HelpcodeShuangpinHelpcode.STORAGE, true)
        store.setBool(SettingKeys.HelpcodeShuangpinHelpcodeDirect.STORAGE, false)
        val screen = screen("LANGUAGE", advanced = true)

        rowTitled(screen, "分号引导末尾辅助码").performClick()
        idle()

        assertTrue(SettingsStore(app).getBool(semicolon.STORAGE, semicolon.DEFAULT))
        assertTrue(tree(rowTitled(screen, "分号引导末尾辅助码")).filterIsInstance<CompoundButton>().first().isChecked)
    }

    @Test
    fun aRecognizerThatDetectsTheLanguageOffersNoChoiceOfOne() {
        SettingsStore(app).setBool(SettingKeys.VoiceInputVoiceInput.STORAGE, true)
        val screen = screen("VOICE")
        ShadowDialog.reset()

        rowTitled(screen, "识别语言").performClick()
        idle()

        assertNull(ShadowDialog.getLatestDialog())
        assertTrue(tree(screen).filterIsInstance<TextView>().any { "自动判断语言" in it.text })
    }
}

/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings.ui

import android.content.DialogInterface
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import app.msime.android.settings.SettingCatalog
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class ShortcutInputTest {
    private val activity by lazy { Robolectric.buildActivity(SettingsActivity::class.java).setup().get() }
    private val storage = SettingKeys.KeybindingsToggleFullWidth.STORAGE

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(descendants(view.getChildAt(i)))
    }

    private fun enter(value: String) {
        val entry = SettingCatalog.entries.first { it.storage == storage }
        val rules = ChordRules.rules(activity, Dialogs(activity, TraditionalDisplay(activity)))
        val row = SettingRows(activity, TraditionalDisplay(activity), rules, {}, {}).add(LinearLayout(activity), entry)
        descendants(row).first { it.hasOnClickListeners() }.performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        descendants(dialog.window!!.decorView).filterIsInstance<EditText>().first().setText(value)
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun aMalformedShortcutIsNotStored() {
        enter("Alt+Q")
        assertNull(SettingsStore(activity).getString(storage, null))
    }

    @Test
    fun aShortcutAlreadyInUseIsNotStored() {
        enter(SettingKeys.KeybindingsTogglePunctuation.DEFAULT)
        assertNull(SettingsStore(activity).getString(storage, null))
    }
}

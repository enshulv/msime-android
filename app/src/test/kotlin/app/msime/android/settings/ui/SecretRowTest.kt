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
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import app.msime.android.credentials.CredentialStatus
import app.msime.android.credentials.CredentialStore
import app.msime.android.credentials.softwareCipher
import app.msime.android.net.belongsTo
import app.msime.android.net.save
import app.msime.android.settings.SettingControl
import app.msime.android.settings.SettingEntry
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingScope
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class SecretRowTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val store by lazy { CredentialStore(folder.root, softwareCipher()) }
    private val activity by lazy { Robolectric.buildActivity(SettingsActivity::class.java).setup().get() }
    private val entry = SettingEntry(
        key = "niutrans.apikey",
        storage = "",
        title = "小牛 API Key",
        scope = SettingScope.SERVICE,
        control = SettingControl.Secret,
        page = null,
        section = "",
        summary = "",
        synonyms = emptyList(),
        editor = "",
        notice = ""
    )

    private fun row(): View {
        SettingsStore(activity).setBool(SettingKeys.GeneralCandidateTranslations.STORAGE, true)
        SettingsStore(activity).setString(SettingKeys.TranslationProvider.STORAGE, "niutrans")
        val rows = SettingRows(activity, TraditionalDisplay(activity), emptyMap(), {}, {}) { store }
        return rows.add(LinearLayout(activity), entry)
    }

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(descendants(view.getChildAt(i)))
    }

    private fun texts(view: View) = descendants(view).filterIsInstance<TextView>().joinToString("\n") { it.text }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun click(row: View) {
        descendants(row).first { it.hasOnClickListeners() }.performClick()
        idle()
    }

    private fun dialog() = ShadowDialog.getLatestDialog() as AlertDialog

    private fun type(value: String) {
        descendants(dialog().window!!.decorView).filterIsInstance<EditText>().first().setText(value)
        dialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        idle()
    }

    private fun status() = store.status(entry.key) as CredentialStatus.Filled

    @Test
    fun theInputSaysWhereTheKeyWillBeSentAndSavesItForThatAddress() {
        val row = row()
        click(row)
        assertTrue(texts(dialog().window!!.decorView), "将发给 api.niutrans.com" in texts(dialog().window!!.decorView))
        type("secret-123456")
        assertTrue(status().belongsTo("https://api.niutrans.com"))
        assertEquals("3456", status().lastFour)
    }

    @Test
    fun aKeyBoundElsewhereNamesBothHostsAndIsNotReusedByItself() {
        store.save(entry.key, "secret-123456", "https://other.example")
        val row = row()
        val shown = texts(row)
        assertTrue(shown, "other.example" in shown && "api.niutrans.com" in shown && "接口地址已改" in shown)
        assertTrue(status().belongsTo("https://other.example"))
        click(row)
        assertTrue(status().belongsTo("https://other.example"))
    }

    @Test
    fun choosingToReuseTheStoredKeyMovesItToTheNewAddress() {
        store.save(entry.key, "secret-123456", "https://other.example")
        val row = row()
        click(row)
        shadowOf(dialog().listView).performItemClick(1)
        idle()
        assertTrue(status().belongsTo("https://api.niutrans.com"))
        assertTrue(texts(row), "接口地址已改" !in texts(row))
    }

    @Test
    fun choosingToRetypeAsksForTheKeyAgain() {
        store.save(entry.key, "secret-123456", "https://other.example")
        val row = row()
        click(row)
        shadowOf(dialog().listView).performItemClick(0)
        idle()
        type("fresh-987654")
        assertEquals("7654", status().lastFour)
        assertTrue(status().belongsTo("https://api.niutrans.com"))
    }
}

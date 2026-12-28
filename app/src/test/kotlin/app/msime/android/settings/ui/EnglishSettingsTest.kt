/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings.ui

import android.app.Activity
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.dictionary.DictionaryActivity
import app.msime.android.home.DiagnosticLogActivity
import app.msime.android.home.HomeActivity
import app.msime.android.home.StatisticsActivity
import app.msime.android.settings.LocalizedCatalog
import app.msime.android.settings.SettingCatalog
import app.msime.android.settings.SettingPage
import app.msime.android.settings.SettingsActivity
import com.google.android.material.textfield.TextInputLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-rUS")
class EnglishSettingsTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val han = Regex("\\p{IsHan}")

    private fun texts(view: View): List<String> {
        val own = buildList {
            if (view is TextView) {
                add(view.text.toString())
                add(view.hint?.toString().orEmpty())
            }
            if (view is TextInputLayout) add(view.hint?.toString().orEmpty())
            add(view.contentDescription?.toString().orEmpty())
        }
        if (view !is ViewGroup) return own
        return own + (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
    }

    private fun chineseOn(
        type: Class<out Activity>,
        page: SettingPage? = null,
        document: String? = null,
        advanced: Boolean = false
    ): List<String> {
        val intent = Intent(context, type)
        if (advanced) intent.putExtra(SettingsActivity.EXTRA_ADVANCED, true)
        if (page != null) intent.putExtra(SettingsActivity.EXTRA_PAGE, page.name)
        if (document != null) intent.putExtra(SettingsActivity.EXTRA_DOCUMENT, document)
        val screen = Robolectric.buildActivity(type, intent).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        return texts(screen.window.decorView).filter(han::containsMatchIn)
            .map { "${type.simpleName} ${page?.name.orEmpty()}: $it" }
    }

    @Test
    fun noPageShowsChineseInEnglish() {
        val settings = (listOf(null) + SettingPage.values()).flatMap { chineseOn(SettingsActivity::class.java, it) } +
            SettingPage.values().flatMap { chineseOn(SettingsActivity::class.java, it, advanced = true) }
        val others = listOf(
            HomeActivity::class.java,
            DictionaryActivity::class.java,
            StatisticsActivity::class.java,
            DiagnosticLogActivity::class.java
        ).flatMap { chineseOn(it) }
        val help = listOf(DocumentPage.HELP, DocumentPage.FAQ)
            .flatMap { chineseOn(SettingsActivity::class.java, document = it) }

        assertEquals("", (settings + others + help).joinToString("\n"))
    }

    @Test
    fun everyShownSettingIsNamedInEnglish() {
        val left = LocalizedCatalog.entries(context).filter { it.page != null }.flatMap {
            listOf(it.title, it.section, it.summary, it.notice) + it.synonyms
        }.filter(han::containsMatchIn)

        assertEquals(emptyList<String>(), left)
    }

    @Test
    fun anEnglishWordFindsItsSetting() {
        val items = SettingsSearch.settings(LocalizedCatalog.entries(context))

        val found = SettingsSearch.search("fuzzy", items)

        assertTrue(found.toString(), found.isNotEmpty())
    }

    @Test
    @Config(qualifiers = "zh-rCN")
    fun theChineseInterfaceKeepsTheContractNames() {
        assertEquals(SettingCatalog.entries, LocalizedCatalog.entries(context))
    }
}

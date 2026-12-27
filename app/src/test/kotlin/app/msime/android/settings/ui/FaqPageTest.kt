/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings.ui

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import app.msime.android.settings.LocalizedCatalog
import app.msime.android.settings.SettingsActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private val QUOTED = Regex("「([^」]+)」")

private fun views(view: View): List<View> = listOf(view) + when (view) {
    is ViewGroup -> (0 until view.childCount).flatMap { views(view.getChildAt(it)) }
    else -> emptyList()
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class FaqPageTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    private fun page(intent: Intent): List<View> {
        val activity = Robolectric.buildActivity(SettingsActivity::class.java, intent).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        return views(activity.window.decorView)
    }

    private fun labels(): Set<String> {
        val strings = R.string::class.java.fields.map { context.getString(it.getInt(null)) }
        val arrays = R.array::class.java.fields.flatMap { field ->
            runCatching { context.resources.getStringArray(field.getInt(null)).toList() }.getOrDefault(emptyList())
        }
        val settings = LocalizedCatalog.entries(context).map { it.title }
        return (strings + arrays + settings).toSet()
    }

    @Test
    fun theHelpSectionOpensTheQuestions() {
        val about = page(Intent(context, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_PAGE, "ABOUT"))
        val link = about.filterIsInstance<TextView>().first { it.text.toString() == "常见问题" }
        var row: View = link
        while (!row.hasOnClickListeners()) row = row.parent as View
        row.performClick()

        val opened = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        val shown = page(opened).filterIsInstance<TextView>().map { it.text.toString() }

        assertTrue(shown.count { it.endsWith("？") } >= 10)
    }

    @Test
    fun everyQuotedNameInTheAnswersIsOnSomeScreen() {
        val questions = context.resources.getIdentifier("faq_topics", "array", context.packageName)
        val quoted = context.resources.getStringArray(questions)
            .flatMap { topic -> QUOTED.findAll(topic).map { it.groupValues[1] }.toList() }
        val labels = labels()

        assertTrue(quoted.isNotEmpty())
        assertEquals(emptyList<String>(), quoted.filter { it !in labels })
    }
}

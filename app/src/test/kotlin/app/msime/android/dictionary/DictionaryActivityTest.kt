/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.dictionary

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import com.google.android.material.tabs.TabLayout
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class DictionaryActivityTest {
    private fun views(view: View): List<View> = listOf(view) + when (view) {
        is ViewGroup -> (0 until view.childCount).flatMap { views(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun textsAfterOpeningWith(content: String): List<String> {
        val directory = RuntimeEnvironment.getApplication().filesDir.apply { mkdirs() }
        File(directory, "user_dict.tsv").writeText(content)
        val activity = Robolectric.buildActivity(DictionaryActivity::class.java).setup().get()
        idle()
        return views(activity.findViewById(android.R.id.content)).filterIsInstance<TextView>()
            .map { it.text.toString() }
    }

    @Test
    fun linesOfTheOldFileThatCouldNotBeReadAreCountedOnThePage() {
        val notice = RuntimeEnvironment.getApplication().getString(R.string.dictionary_unimported_lines, 2)
        val shown = textsAfterOpeningWith("only-one-column\nk\t\t1\nni'hao\t你好\t1\n")

        assertTrue(shown.toString(), notice in shown)
    }

    @Test
    fun aCleanOldFileShowsNoNotice() {
        val shown = textsAfterOpeningWith("=msime\tMsime\t1\ndz\t我的地址\t1\n")
        val opening = RuntimeEnvironment.getApplication().getString(R.string.dictionary_unimported_lines, 0)
            .substringBefore("0")

        assertTrue(shown.toString(), shown.none { it.startsWith(opening) })
    }

    @Test
    fun aLearnedEnglishWordIsListedWithoutItsInternalKey() {
        val directory = RuntimeEnvironment.getApplication().filesDir.apply { mkdirs() }
        File(directory, "user_dict.tsv").writeText("=msime\tMsime\t3\n")

        val activity = Robolectric.buildActivity(DictionaryActivity::class.java).setup().get()
        idle()
        val content = activity.findViewById<View>(android.R.id.content)
        val tabs = views(content).filterIsInstance<TabLayout>().single()
        val english = activity.getString(R.string.dictionary_tab_english)
        tabs.selectTab((0 until tabs.tabCount).map { tabs.getTabAt(it)!! }.single { it.text == english })
        idle()

        val shown = views(content).filterIsInstance<TextView>().map { it.text.toString() }.filter { "Msime" in it }
        assertTrue(shown.toString(), shown.isNotEmpty())
        assertTrue(shown.toString(), shown.none { "=msime" in it })
    }
}

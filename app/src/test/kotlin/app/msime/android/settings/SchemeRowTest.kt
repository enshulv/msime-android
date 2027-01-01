/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.google.android.material.chip.Chip
import org.junit.Assert.assertEquals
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
class SchemeRowTest {
    private val app get() = RuntimeEnvironment.getApplication()

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(descendants(view.getChildAt(i)))
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun row(screen: SettingsActivity): View {
        val title = descendants(screen.window.decorView).filterIsInstance<TextView>()
            .first { it.text.toString() == "双拼方案" }
        return generateSequence<View>(title) { it.parent as? View }.first { it.hasOnClickListeners() }
    }

    private fun texts(view: View) = descendants(view).filterIsInstance<TextView>().map { it.text.toString() }.toList()

    @Test
    fun theRowNamesTheCustomLayoutUntilABuiltInOneIsChosen() {
        val choice = CustomSchemeChoice(SettingsStore(app))
        choice.useLayout("mine")
        val intent = Intent(app, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_PAGE, "LANGUAGE")
        val screen = Robolectric.buildActivity(SettingsActivity::class.java, intent).setup().get()
        idle()
        assertTrue(texts(row(screen)).toString(), "自定义：mine" in texts(row(screen)))

        row(screen).performClick()
        idle()
        val list = (ShadowDialog.getLatestDialog() as AlertDialog).listView
        assertEquals(-1, list.checkedItemPosition)
        shadowOf(list).performItemClick(0)
        idle()

        assertNull(choice.customLayout())
        assertTrue(texts(row(screen)).toString(), "小鹤双拼" in texts(row(screen)))
    }

    @Test
    fun theInputPageShowsTheCustomLayoutAndOneTapOnABuiltInOneReplacesIt() {
        val store = SettingsStore(app)
        store.setInt(SettingKeys.InputSchema.STORAGE, 1)
        val choice = CustomSchemeChoice(store)
        choice.useLayout("mine")
        val intent = Intent(app, SettingsActivity::class.java)
            .putExtra(SettingsActivity.EXTRA_DESIGN_PAGE, "input")
        val screen = Robolectric.buildActivity(SettingsActivity::class.java, intent).setup().visible().get()
        idle()
        fun chips() = descendants(screen.window.decorView).filterIsInstance<Chip>()
            .filter { it.tag == null }
            .toList()
        fun chosen() = chips().filter { it.isChecked }.map { it.text.toString() }

        assertEquals(listOf("自定义：mine"), chosen())
        chips().first { it.text.toString() == "小鹤双拼" }.performClick()
        idle()

        assertNull(choice.customLayout())
        assertEquals(listOf("小鹤双拼"), chosen())
    }
}

/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class WubiTablesPageTest {
    private val context get() = RuntimeEnvironment.getApplication()

    private fun views(view: View): List<View> = listOf(view) +
        (
            (view as? ViewGroup)?.let { group -> (0 until group.childCount).flatMap { views(group.getChildAt(it)) } }
                ?: emptyList()
            )

    private fun page(): List<View> {
        val activity = Robolectric.buildActivity(WubiTablesActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        return views(activity.findViewById(android.R.id.content))
    }

    private fun showing(shown: List<View>, text: Int) =
        shown.filterIsInstance<TextView>().single { it.text.toString() == context.getString(text) }

    private fun tappable(view: View): Boolean =
        generateSequence(view) { it.parent as? View }.any { it.hasOnClickListeners() }

    @Test
    fun everyVersionRowSaysWhatTappingItDoesAndTheFormatNoteCannotBeTapped() {
        File(context.filesDir, "dict").mkdirs()
        File(context.filesDir, "dict/wubi98.msd").writeText("x")
        File(context.filesDir, "wubi/custom").mkdirs()
        File(context.filesDir, "wubi/custom/wubi86.msd").writeText("x")
        val shown = page()
        assertTrue(tappable(showing(shown, R.string.wubi_table_imported)))
        assertTrue(tappable(showing(shown, R.string.wubi_table_shipped)))
        assertTrue(tappable(showing(shown, R.string.wubi_table_none)))
        assertFalse(tappable(showing(shown, R.string.wubi_table_format)))
    }
}

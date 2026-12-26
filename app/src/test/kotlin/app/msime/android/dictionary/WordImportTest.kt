/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.dictionary

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.Toolbar
import app.msime.android.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

private const val WAIT_STEPS = 500
private const val WAIT_STEP_MILLIS = 10L

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class WordImportTest {
    @Test
    fun rejectedLinesAreNotCountedAsImported() {
        val screen = Robolectric.buildActivity(DictionaryActivity::class.java).setup().visible().get()
        val clipboard = screen.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("words", "ce'shi\t策试\nce'shi\t坏\u0001词"))
        val menu = checkNotNull(toolbarIn(screen.window.decorView)).menu
        menu.performIdentifierAction(R.string.dictionary_import_clipboard, 0)

        val expected = screen.resources.getString(R.string.dictionary_clipboard_name)
        var message = ""
        for (step in 0 until WAIT_STEPS) {
            shadowOf(Looper.getMainLooper()).idle()
            val dialog = ShadowDialog.getLatestDialog() as? AlertDialog
            message = dialog?.findViewById<TextView>(android.R.id.message)?.text?.toString().orEmpty()
            if (expected in message) break
            Thread.sleep(WAIT_STEP_MILLIS)
        }
        assertEquals("成功导入 1 条，跳过 0 条（已存在），失败 1 条", message.lineSequence().first())
    }

    private fun toolbarIn(view: View): Toolbar? = when (view) {
        is Toolbar -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { toolbarIn(view.getChildAt(it)) }
        else -> null
    }
}

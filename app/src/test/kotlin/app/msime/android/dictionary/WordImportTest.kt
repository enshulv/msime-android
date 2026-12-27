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
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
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

    @Test
    fun wordsFromTheOldDictionaryFileAreListedAfterTheUpgrade() {
        val directory = RuntimeEnvironment.getApplication().filesDir.apply { mkdirs() }
        File(directory, "user_dict.tsv").writeText("ni'hao\t拟嚎\t3\n")

        val screen = Robolectric.buildActivity(DictionaryActivity::class.java).setup().visible().get()
        var shown = emptyList<String>()
        for (step in 0 until WAIT_STEPS) {
            shadowOf(Looper.getMainLooper()).idle()
            shown = textsIn(screen.window.decorView)
            if (shown.any { "拟嚎" in it }) break
            Thread.sleep(WAIT_STEP_MILLIS)
        }

        assertTrue(shown.toString(), shown.any { "拟嚎" in it })
        assertTrue(File(directory, "user_dict.tsv.migrated").isFile)
    }

    private fun textsIn(view: View): List<String> = when (view) {
        is TextView -> listOf(view.text.toString())
        is ViewGroup -> (0 until view.childCount).flatMap { textsIn(view.getChildAt(it)) }
        else -> emptyList()
    }

    private fun toolbarIn(view: View): Toolbar? = when (view) {
        is Toolbar -> view
        is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { toolbarIn(view.getChildAt(it)) }
        else -> null
    }
}

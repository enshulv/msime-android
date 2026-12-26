/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.dictionary

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WordImportTest {
    @Test
    fun rejectedLinesAreNotCountedAsImported() {
        val screen = Robolectric.buildActivity(DictionaryActivity::class.java).setup().get()
        val clipboard = screen.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("words", "ce'shi\t测试词\nce'shi\t坏\u0001词"))
        DictionaryActivity::class.java.getDeclaredMethod("importWords")
            .apply { isAccessible = true }
            .invoke(screen)
        assertEquals("已导入 1 条", ShadowToast.getTextOfLatestToast())
    }
}

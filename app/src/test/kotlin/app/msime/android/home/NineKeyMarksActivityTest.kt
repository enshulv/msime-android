/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import app.msime.android.settings.NineKeyMarks
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.SettingsTransfer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class NineKeyMarksActivityTest {
    private val marks get() = NineKeyMarks(SettingsStore(RuntimeEnvironment.getApplication()))

    private fun page() = Robolectric.buildActivity(NineKeyMarksActivity::class.java).setup().get()

    private fun View.all(): List<View> = listOf(this) +
        (this as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { g.getChildAt(it).all() } }.orEmpty()

    private fun NineKeyMarksActivity.add(mark: String) {
        window.decorView.all().filterIsInstance<EditText>().single().setText(mark)
        tap("添加")
    }

    private fun NineKeyMarksActivity.delete(mark: String) =
        window.decorView.all().single { it.contentDescription == "删除 $mark" }.performClick()

    @Test
    fun symbolsAreAddedDeletedAndRestored() {
        val page = page()
        page.add("～")
        page.delete("，")
        assertEquals(listOf("。", "？", "！", "：", "、", "～"), marks.read())
        page.tap("恢复默认")
        assertEquals(NineKeyMarks.DEFAULT, marks.read())
    }

    @Test
    fun whatCannotBeAddedIsSaidAndNotStored() {
        val page = page()
        page.add("abcde")
        assertEquals("最多 4 个字符", ShadowToast.getTextOfLatestToast())
        page.add("。")
        assertEquals("已经有这个符号了", ShadowToast.getTextOfLatestToast())
        (1..14).forEach { page.add("a$it") }
        page.add("zz")
        assertEquals("最多 20 个", ShadowToast.getTextOfLatestToast())
        assertEquals(20, marks.read().size)
    }

    @Test
    fun theLastSymbolStays() {
        val page = page()
        listOf("，", "。", "？", "！", "：", "、").forEach { page.delete(it) }
        assertEquals(listOf("、"), marks.read())
        assertEquals("至少留一个符号", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun theSymbolsAreBackedUpAndAnOlderBackupBringsTheUsualOnes() {
        val store = SettingsStore(RuntimeEnvironment.getApplication())
        val transfer = SettingsTransfer(store, { it() })
        marks.write(listOf("～", ","))
        val backup = transfer.export()
        marks.restore()

        transfer.restore(backup)
        assertEquals(listOf("～", ","), marks.read())

        transfer.restore("{}")
        assertEquals(NineKeyMarks.DEFAULT, marks.read())
        assertTrue(backup, "android.nine_key_marks" in backup)
    }
}

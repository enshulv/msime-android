/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Test

class CandidateMenuTest {
    private val settings = SettingsStore(FakeContext())
    private val calls = mutableListOf<String>()
    private var chinese = true

    private val menu = CandidateMenu(
        CandidateMenu.Actions(
            chinese = { chinese },
            pin = { calls.add("pin $it") },
            delete = { calls.add("delete $it") },
            copy = { calls.add("copy $it") },
            selectHan = { index, last -> calls.add("han $index $last") }
        ),
        settings
    )

    private fun labels(text: String, sensitive: Boolean = false) = menu.items(3, text, sensitive).map { it.label }

    private val learning = listOf("置顶该候选", "从用户词库删除")
    private val edges = listOf("上屏首字", "上屏末字")

    @Test
    fun aWordOffersItsFirstAndLastCharacter() {
        assertEquals(learning + edges + "复制", labels("中国"))
        assertEquals(edges + "复制", labels("中国", sensitive = true))
        menu.items(3, "中国", false).filter { it.label in edges }.forEach { it.action() }
        assertEquals(listOf("han 3 false", "han 3 true"), calls)
    }

    @Test
    fun fewerThanTwoHanCharactersOfferNeither() {
        for (text in listOf("中", "T恤", "OK", "😀😀")) assertEquals(text, learning + "复制", labels(text))
        assertEquals(learning + edges + "复制", labels("\uD840\uDC00好"))
    }

    @Test
    fun theEntriesFollowTheSettingAndTheLanguage() {
        settings.setBool("input.word_to_character", false)
        assertEquals(learning + "复制", labels("中国"))
        settings.setBool("input.word_to_character", true)
        chinese = false
        assertEquals(learning + "复制", labels("中国"))
    }

    @Test
    fun theOtherEntriesActOnTheTextShown() {
        menu.items(0, "中", false).forEach { it.action() }
        assertEquals(listOf("pin 中", "delete 中", "copy 中"), calls)
    }
}

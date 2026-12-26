/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.R
import app.msime.android.engine.CandidateActions
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import app.msime.android.testing.permit
import org.junit.Assert.assertEquals
import org.junit.Test

class CandidateMenuTest {
    private val settings = SettingsStore(FakeContext())
    private val calls = mutableListOf<String>()
    private var chinese = true
    private var offered = CandidateActions(pin = true, fix = false, delete = true, forget = false)
    private var fixedAt = 0
    private val labelsByName = mapOf(
        R.string.candidate_pin to "置顶该候选",
        R.string.candidate_delete to "删除",
        R.string.candidate_forget to "清除学习记录",
        R.string.candidate_fix to "固定到",
        R.string.candidate_fixed_at to "固定到（现在第 %d 位）",
        R.string.candidate_unfix to "取消固定",
        R.string.candidate_first_character to "上屏首字",
        R.string.candidate_last_character to "上屏末字",
        R.string.candidate_copy to "复制"
    )

    private val menu = CandidateMenu(
        CandidateMenu.Actions(
            chinese = { chinese },
            capabilities = { offered },
            fixedPosition = { fixedAt },
            fix = { _, text, position -> calls.add("fix $text $position") },
            pin = { _, text -> calls.add("pin $text") },
            delete = { _, text -> calls.add("delete $text") },
            copy = { calls.add("copy $it") },
            selectHan = { index, last -> calls.add("han $index $last") }
        ),
        settings
    ) { name -> labelsByName.getValue(name) }

    private fun labels(text: String, sensitive: Boolean = false) =
        menu.items(3, text, permit.takeUnless { sensitive }).map { it.label }

    private val learning = listOf("置顶该候选", "删除")
    private val edges = listOf("上屏首字", "上屏末字")

    @Test
    fun aWordOffersItsFirstAndLastCharacter() {
        assertEquals(learning + edges + "复制", labels("中国"))
        assertEquals(edges + "复制", labels("中国", sensitive = true))
        menu.items(3, "中国", permit).filter { it.label in edges }.forEach { it.action() }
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
        menu.items(0, "中", permit).forEach { it.action() }
        assertEquals(listOf("pin 中", "delete 中", "copy 中"), calls)
    }

    @Test
    fun onlyWhatTheEngineOffersIsListed() {
        offered = CandidateActions(pin = false, fix = false, delete = false, forget = false)
        assertEquals(listOf("复制"), labels("中"))
        offered = CandidateActions(pin = true, fix = false, delete = false, forget = true)
        assertEquals(listOf("置顶该候选", "清除学习记录", "复制"), labels("是"))
        menu.items(0, "是", permit).single { it.label == "清除学习记录" }.action()
        assertEquals(listOf("delete 是"), calls)
    }

    @Test
    fun aWordCanBeFixedToOneOfFivePlaces() {
        offered = CandidateActions(pin = true, fix = true, delete = true, forget = false)
        val row = menu.items(2, "工", permit).single { it.label == "固定到" }
        assertEquals(listOf("1", "2", "3", "4", "5"), row.choices.map { it.label })
        row.choices[1].action()
        assertEquals(listOf("fix 工 2"), calls)
    }

    @Test
    fun aFixedWordShowsItsPlaceAndCanBeReleased() {
        offered = CandidateActions(pin = true, fix = true, delete = true, forget = false)
        fixedAt = 3
        val row = menu.items(2, "工", permit).single { it.label == "固定到（现在第 3 位）" }
        assertEquals(listOf("1", "2", "3", "4", "5", "取消固定"), row.choices.map { it.label })
        row.choices.last().action()
        assertEquals(listOf("fix 工 0"), calls)
    }

    @Test
    fun aSensitiveFieldOffersNoAdjustment() {
        offered = CandidateActions(pin = true, fix = true, delete = true, forget = true)
        assertEquals(listOf("复制"), labels("中", sensitive = true))
    }
}

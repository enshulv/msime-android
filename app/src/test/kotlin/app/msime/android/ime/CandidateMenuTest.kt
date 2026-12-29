/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.R
import app.msime.android.engine.CandidateActions
import app.msime.android.testing.permit
import org.junit.Assert.assertEquals
import org.junit.Test

class CandidateMenuTest {
    private val calls = mutableListOf<String>()
    private var offered = CandidateActions(pin = true, fix = true, delete = true, forget = false)
    private var fixedAt = 0
    private val labelsByName = mapOf(
        R.string.candidate_fix_first to "固首",
        R.string.candidate_unfix_first to "取消固首",
        R.string.candidate_unfix to "取消固定",
        R.string.candidate_delete to "删除"
    )

    private val menu = CandidateMenu(
        CandidateMenu.Actions(
            capabilities = { offered },
            fixedPosition = { fixedAt },
            fix = { _, text, position -> calls.add("fix $text $position") },
            delete = { _, text -> calls.add("delete $text") }
        )
    ) { name -> labelsByName.getValue(name) }

    private fun labels(sensitive: Boolean = false) =
        menu.items(3, "中国", permit.takeUnless { sensitive }).map { it.label }

    @Test
    fun aWordOffersFixingItFirstAndDeletingIt() {
        assertEquals(listOf("固首", "删除"), labels())
        menu.items(3, "中国", permit).forEach { it.action() }
        assertEquals(listOf("fix 中国 1", "delete 中国"), calls)
    }

    @Test
    fun aWordAlreadyFirstOffersReleasingIt() {
        fixedAt = 1
        assertEquals(listOf("取消固首", "删除"), labels())
        menu.items(3, "中国", permit).first().action()
        assertEquals(listOf("fix 中国 0"), calls)
    }

    @Test
    fun aWordFixedFurtherDownByAnEarlierVersionCanStillBeReleased() {
        for (place in 2..5) {
            fixedAt = place
            assertEquals(listOf("取消固定", "删除"), labels())
        }
        menu.items(3, "中国", permit).first().action()
        assertEquals(listOf("fix 中国 0"), calls)
    }

    @Test
    fun whatTheWordCannotDoIsLeftOut() {
        offered = CandidateActions(pin = true, fix = true, delete = false, forget = true)
        assertEquals(listOf("固首"), labels())
        offered = CandidateActions(pin = true, fix = false, delete = true, forget = false)
        assertEquals(listOf("删除"), labels())
        offered = CandidateActions(pin = true, fix = false, delete = false, forget = true)
        assertEquals(emptyList<String>(), labels())
    }

    @Test
    fun aSensitiveFieldHasNoMenu() {
        assertEquals(emptyList<String>(), labels(sensitive = true))
    }
}

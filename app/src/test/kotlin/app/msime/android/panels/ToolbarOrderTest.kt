/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import app.msime.android.settings.SettingKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private val rules =
    ToolbarRules(listOf("settings", "trad", "clipboard", "emoji"), SettingKeys.AndroidToolbarItems.MAX_ITEMS)

class ToolbarOrderTest {
    private fun order(vararg ids: String) = ToolbarOrder.of(ids.toList(), rules)
    private val factory = ToolbarOrder.of(rules.factory, rules)

    @Test
    fun everyIdInTheContractHasATool() =
        assertEquals(SettingKeys.AndroidToolbarItems.ITEMS, ToolbarTool.entries.map { it.id })

    @Test
    fun unknownRepeatedAndSurplusIdsAreSkipped() {
        assertEquals(listOf("emoji", "hide"), order("emoji", "nope", "emoji", "hide").ids)
        assertEquals(
            listOf("settings", "trad", "clipboard", "emoji", "symbols", "punct"),
            order("settings", "trad", "clipboard", "emoji", "symbols", "punct", "width", "hide").ids
        )
    }

    @Test
    fun movingAToolReordersTheOthers() {
        assertEquals(listOf("emoji", "settings", "trad", "clipboard"), factory.move(ToolbarTool.EMOJI, 0).ids)
        assertEquals(listOf("trad", "clipboard", "emoji", "settings"), factory.move(ToolbarTool.SETTINGS, 99).ids)
    }

    @Test
    fun togglingRemovesOrAppends() {
        assertEquals(listOf("settings", "clipboard", "emoji"), factory.toggle(ToolbarTool.TRAD)!!.ids)
        assertEquals(rules.factory + "one_handed", factory.toggle(ToolbarTool.ONE_HANDED)!!.ids)
    }

    @Test
    fun aFullBarRefusesAnotherToolButStillRemoves() {
        val full = order("settings", "trad", "clipboard", "emoji", "symbols", "punct")
        assertNull(full.toggle(ToolbarTool.HIDE))
        assertEquals(5, full.toggle(ToolbarTool.PUNCT)!!.ids.size)
    }
}

/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.View
import app.msime.android.panels.KeyboardPanel
import org.junit.Assert.assertEquals
import org.junit.Test

class SurfaceTest {
    @Test
    fun theTopStripShowsCandidatesOnlyWhileComposing() {
        assertEquals(Shown(toolbar = true, keyboard = true), Surface.Keyboard.shown(composing = false, ready = true))
        assertEquals(
            Shown(candidateBar = true, preedit = true, keyboard = true),
            Surface.Keyboard.shown(composing = true, ready = true)
        )
    }

    @Test
    fun aPanelTakesTheKeyboardAreaEvenWhileComposing() {
        assertEquals(
            Shown(toolbar = true, panel = Surface.Menu),
            Surface.Menu.shown(composing = true, ready = true)
        )
    }

    @Test
    fun aPanelThatCoversTheTopRowShowsNeitherToolbarNorCandidates() {
        val panel = object : KeyboardPanel {
            override val title = ""
            override val description = ""
            override val view: View get() = error("unused")
            override val coversTopRow = true
        }
        assertEquals(
            Shown(panel = Surface.Custom(panel)),
            Surface.Custom(panel).shown(composing = true, ready = true)
        )
    }

    @Test
    fun theExpandedGridClosesWhenTheCompositionEnds() {
        val expanded = Surface.Expanded(null)
        assertEquals(expanded, expanded.settle(composing = true))
        assertEquals(Surface.Keyboard, expanded.settle(composing = false))
        assertEquals(Shown(preedit = true, expanded = true), expanded.shown(composing = true, ready = true))
    }

    @Test
    fun whileTheEngineLoadsOnlyTheNoticeAndKeysShow() {
        assertEquals(
            Shown(candidateBar = true, keyboard = true),
            Surface.Keyboard.shown(composing = false, ready = false)
        )
    }
}

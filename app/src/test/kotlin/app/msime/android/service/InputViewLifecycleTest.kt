/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import app.msime.android.R
import app.msime.android.core.MsimeInputService
import app.msime.android.ime.KeyboardFeatures
import app.msime.android.ime.PanelHost
import app.msime.android.ime.QuickModes
import app.msime.android.ime.Surface
import app.msime.android.panels.ToolbarView
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
class InputViewLifecycleTest {
    private val harness = ServiceHarness()

    private fun field(owner: Any, name: String): Any = generateSequence<Class<*>>(owner.javaClass) { it.superclass }
        .flatMap { it.declaredFields.asSequence() }
        .first { it.name == name }
        .also { it.isAccessible = true }
        .get(owner)!!

    private val surface: Surface get() = (field(harness.service, "panels") as PanelHost).surface

    private val root: View get() = field(harness.service, "rootView") as View

    private fun View.all(): List<View> {
        val group = this as? ViewGroup ?: return listOf(this)
        return listOf(this) + (0 until group.childCount).flatMap { group.getChildAt(it).all() }
    }

    private fun button(name: String): View = root.findViewById<ToolbarView>(R.id.toolbar).all()
        .first { it.contentDescription == name }

    private fun hideTheKeyboard() = harness.service.onFinishInputView(false)

    @Test
    fun hidingTheKeyboardLeavesTheMenu() {
        button("功能菜单").performClick()
        assertEquals(Surface.Menu, surface)
        hideTheKeyboard()
        assertEquals(Surface.Keyboard, surface)
    }

    @Test
    fun hidingTheKeyboardClosesTheToolbarEditor() {
        button("设置").performLongClick()
        val editor: View = root.findViewById(R.id.toolbar_editor)
        assertEquals(View.VISIBLE, editor.visibility)
        hideTheKeyboard()
        assertEquals(View.GONE, editor.visibility)
    }

    @Test
    fun rebuildingTheInputViewKeepsOneQuickModeListener() {
        harness.service.onCreateInputView()
        val features = field(field(harness.service, "features") as KeyboardFeatures, "features") as List<*>
        assertEquals(1, features.count { it is QuickModes })
    }
}

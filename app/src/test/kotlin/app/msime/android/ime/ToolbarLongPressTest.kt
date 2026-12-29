/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.app.Activity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.home.ToolbarSettingsActivity
import app.msime.android.panels.ToolbarView
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ToolbarLongPressTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private var softKeys = true

    private val host = object : KeyboardChrome.Host {
        override fun ready() = false

        override fun refresh() = Unit

        override fun toolbarBuilt(toolbar: ViewGroup) = Unit

        override fun openMenu() = Unit

        override fun openSettings() = Unit

        override fun openDictionary() = Unit

        override fun openClipboard() = Unit

        override fun openEmoji() = Unit

        override fun openSymbols() = Unit

        override fun openKeyboardSwitcher() = Unit

        override fun restyle() = Unit

        override fun closePanels() = Unit

        override fun hideKeyboard() = Unit
    }

    private val root: View = LayoutInflater.from(activity).inflate(R.layout.ime_input, null).also {
        KeyboardChrome(SettingsStore(activity), { MsimeEngine() }, host) { softKeys }.attach(it)
    }

    private fun longPressToolbar() {
        root.findViewById<ToolbarView>(R.id.toolbar).getChildAt(0).performLongClick()
    }

    private fun opened() = shadowOf(activity).nextStartedActivity?.component?.className

    @Test
    fun aHiddenSoftKeyboardSendsTheLongPressToTheSettingsPage() {
        softKeys = false

        longPressToolbar()

        assertEquals(ToolbarSettingsActivity::class.java.name, opened())
        assertEquals(View.GONE, root.findViewById<View>(R.id.toolbar_editor).visibility)
    }

    @Test
    fun aShownSoftKeyboardKeepsTheEditorInTheKeyboard() {
        longPressToolbar()

        assertNull(opened())
    }
}

/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.View
import app.msime.android.keyboard.KeyPopup

class KeyMenus(private val popup: () -> KeyPopup?, private val anchor: () -> View?) {
    fun languages(items: List<KeyPopup.MenuItem>) {
        val target = popup() ?: return
        val view = anchor() ?: return
        target.showMenu(view, ArrayList(items))
    }
}

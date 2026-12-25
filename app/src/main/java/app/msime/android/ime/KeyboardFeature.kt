/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo

interface KeyboardFeature {
    fun attached(root: View) {}

    fun toolbarBuilt(toolbar: ViewGroup) {}

    fun inputStarted(info: EditorInfo?, restarting: Boolean) {}

    fun inputViewFinished() {}

    fun selectionChanged(start: Int, end: Int) {}

    fun viewUpdated() {}

    fun key(event: KeyEvent): Boolean = false

    fun trimMemory() {}

    fun destroyed() {}
}

class KeyboardFeatures {
    private val features = ArrayList<KeyboardFeature>()

    fun add(feature: KeyboardFeature) {
        features.add(feature)
    }

    fun attached(root: View) = features.forEach { it.attached(root) }

    fun toolbarBuilt(toolbar: ViewGroup) = features.forEach { it.toolbarBuilt(toolbar) }

    fun inputStarted(info: EditorInfo?, restarting: Boolean) = features.forEach { it.inputStarted(info, restarting) }

    fun inputViewFinished() = features.forEach { it.inputViewFinished() }

    fun selectionChanged(start: Int, end: Int) = features.forEach { it.selectionChanged(start, end) }

    fun viewUpdated() = features.forEach { it.viewUpdated() }

    fun key(event: KeyEvent): Boolean = features.any { it.key(event) }

    fun trimMemory() = features.forEach { it.trimMemory() }

    fun destroyed() = features.forEach { it.destroyed() }
}

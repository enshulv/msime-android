/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.inputmethod.EditorInfo

class ClipboardLockFollower(private val clips: ClipboardController) : KeyboardFeature {
    override fun inputStarted(info: EditorInfo?, restarting: Boolean) = clips.inputStarted()

    override fun viewUpdated() = clips.followLock()

    override fun destroyed() = clips.release()
}

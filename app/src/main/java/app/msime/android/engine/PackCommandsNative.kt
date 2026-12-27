/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.engine

import app.msime.android.core.MsimeEngine

private object PackCommandsNative {
    @JvmStatic external fun nativeSetPackCommands(handle: Long, lines: String)
}

fun MsimeEngine.setPackCommands(lines: String) = withHandle { PackCommandsNative.nativeSetPackCommands(it, lines) }

/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.engine

import java.io.File

private object CodeTableNative {
    init {
        System.loadLibrary("msime")
    }

    @JvmStatic external fun importTable(source: String, target: String): String
}

fun importCodeTable(source: File, target: File): String =
    CodeTableNative.importTable(source.absolutePath, target.absolutePath)

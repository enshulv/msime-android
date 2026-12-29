/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.engine

import app.msime.android.core.MsimeEngine

fun loadTraditionalText(tablesDirectory: String, country: String): (String) -> String {
    val engine = MsimeEngine()
    engine.loadConversionTables(tablesDirectory)
    engine.setRegion(country)
    engine.setOption(MsimeEngine.OPT_TRADITIONAL, true)
    return engine::convertText
}

/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.engine

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class DepartureTableTest {
    @Test
    fun everyDepartureHasARowSayingWhatHappensToTheComposition() {
        val section = File("../docs/architecture.md").readText().substringAfter("\n## 离开组合\n").substringBefore("\n## ")
        val rows = Regex("(?m)^\\| `(\\w+)` \\|").findAll(section).map { it.groupValues[1].lowercase() }.toList()
        assertEquals(Departure.entries.map { it.name.replace("_", "").lowercase() }, rows)
    }
}

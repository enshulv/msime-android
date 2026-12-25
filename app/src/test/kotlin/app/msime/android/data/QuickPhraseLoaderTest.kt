/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import org.junit.Assert.assertEquals
import org.junit.Test

class QuickPhraseLoaderTest {
    private var stored: String? = null
    private var accepts = true
    private val imported = mutableListOf<String>()
    private val loader = QuickPhraseLoader(
        { stored },
        { lines ->
            imported.add(lines)
            accepts
        },
        { stored = null }
    )

    @Test
    fun storedLinesMoveToTheEngineOnce() {
        stored = "dz\t地址\nyx\t邮箱"
        loader.load()
        loader.load()
        assertEquals(listOf("dz\t地址\nyx\t邮箱"), imported)
        assertEquals(null, stored)
    }

    @Test
    fun storedLinesStayUntilTheEngineHasKeptThem() {
        stored = "dz\t地址"
        accepts = false
        loader.load()
        assertEquals("dz\t地址", stored)
        accepts = true
        loader.load()
        assertEquals(null, stored)
    }

    @Test
    fun nothingStoredMeansNothingImported() {
        loader.load()
        stored = ""
        loader.load()
        assertEquals(emptyList<String>(), imported)
    }
}

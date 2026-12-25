/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.core

import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Test

class EngineSynchronizedTest {
    @Test
    fun everyCallIntoTheSessionHoldsTheEngineLock() {
        val unlocked = MsimeEngine::class.java.declaredMethods
            .filter { Modifier.isPublic(it.modifiers) && !Modifier.isStatic(it.modifiers) && !it.isSynthetic }
            .filterNot { Modifier.isSynchronized(it.modifiers) || it.name == "getMode" || it.name == "getScheme" }
            .map { it.name }
        assertEquals(emptyList<String>(), unlocked)
    }
}

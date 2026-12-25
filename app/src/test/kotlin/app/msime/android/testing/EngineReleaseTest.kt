/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.testing

import app.msime.android.core.MsimeEngine
import app.msime.android.dictionary.DictionaryActivity
import app.msime.android.service.ServiceHarness
import org.junit.Assert.assertEquals
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class EngineReleaseTest {
    private val MsimeEngine.alive: Boolean get() = withHandle { it != 0L }

    @Test
    fun step1BuildsTwoServicesAndAScreen() {
        val first = ServiceHarness()
        val second = ServiceHarness()
        first.type("ni")
        second.type("hao")
        assertEquals(listOf("ni", "hao"), listOf(first.engine.raw(), second.engine.raw()))
        val screen = Robolectric.buildActivity(DictionaryActivity::class.java).setup().get()
        val field = DictionaryActivity::class.java.getDeclaredField("engine").also { it.isAccessible = true }
        built = listOf(first.engine, second.engine, field.get(screen) as MsimeEngine)
        assertEquals(3, built.count { it.alive })
    }

    @Test
    fun step2FindsNoneOfTheirEnginesAlive() {
        assertEquals(3, built.size)
        assertEquals(0, built.count { it.alive })
    }

    private companion object {
        var built = emptyList<MsimeEngine>()
    }
}

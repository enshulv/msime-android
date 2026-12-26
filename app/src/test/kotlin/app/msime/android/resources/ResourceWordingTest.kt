/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.resources

import app.msime.android.neural.neuralModelSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-rUS")
class ResourceWordingTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val packs = listOf(PACK_DISCIPLINES, PACK_WORKS, PACK_PLACES_BRANDS, PACK_NAMES)

    private fun shown(spec: ResourceSpec) =
        listOf(spec.name, spec.purpose, spec.licence, spec.attribution).map(context::getString)

    private fun assertPacksCarryTheirCredit() {
        for (spec in packs.map { id -> resourceCatalog.single { it.id == id } }) {
            val credit = context.getString(spec.attribution)
            assertTrue(spec.id, "creativecommons.org/licenses/by" in credit)
        }
    }

    @Test
    fun theEnglishPagesShowNoChineseForAnyResource() {
        val han = Regex("\\p{IsHan}")

        val left = (resourceCatalog + neuralModelSpec).flatMap(::shown).filter(han::containsMatchIn)

        assertEquals(emptyList<String>(), left)
        assertPacksCarryTheirCredit()
        assertHandwritingCreditsHershey()
    }

    private fun assertHandwritingCreditsHershey() {
        val credit = context.getString(resourceCatalog.single { it.id == HANDWRITING_ENGLISH }.attribution)
        assertTrue("Dr. A. V. Hershey" in credit)
        assertTrue("James Hurt" in credit)
    }

    @Test
    @Config(qualifiers = "zh-rCN")
    fun theCreditsAreCarriedInChinese() {
        assertPacksCarryTheirCredit()
        assertHandwritingCreditsHershey()
    }
}

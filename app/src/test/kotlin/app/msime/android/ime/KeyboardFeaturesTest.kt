/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardFeaturesTest {
    @Test
    fun everyFeatureHearsEveryEventInTheOrderItWasAdded() {
        val heard = mutableListOf<String>()
        val features = KeyboardFeatures()
        for (name in listOf("a", "b")) {
            features.add(object : KeyboardFeature {
                override fun selectionChanged(start: Int, end: Int, composingStart: Int, composingEnd: Int) {
                    heard.add("$name $start $end $composingStart $composingEnd")
                }

                override fun destroyed() {
                    heard.add("$name destroyed")
                }
            })
        }
        features.selectionChanged(1, 2, 0, 3)
        features.destroyed()
        assertEquals(listOf("a 1 2 0 3", "b 1 2 0 3", "a destroyed", "b destroyed"), heard)
    }
}

/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import app.msime.android.testing.assertMatchesGolden
import org.junit.Test

class PublishedSettingsTest {
    @Test
    fun publishedKeysDefaultsAndChoicesMatchGolden() {
        val published = SettingKeys::class.java.declaredClasses.mapNotNull { setting ->
            fun constant(name: String) = setting.declaredFields.firstOrNull { it.name == name }
                ?.also { it.isAccessible = true }?.get(null)
            val storage = constant("STORAGE") as String? ?: return@mapNotNull null
            if (storage.isEmpty()) return@mapNotNull null
            val choices = (constant("VALUES") ?: constant("ALLOWED")) as List<*>?
            listOfNotNull(storage, constant("DEFAULT"), choices?.joinToString(",")).joinToString(" ")
        }
        assertMatchesGolden("published-settings", published.sorted().joinToString("") { "$it\n" })
    }
}

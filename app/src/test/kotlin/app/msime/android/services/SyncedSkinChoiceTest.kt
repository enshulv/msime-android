/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.services

import app.msime.android.data.backup.Restore
import app.msime.android.data.backup.RestoreMode
import app.msime.android.data.backup.SecretsPort
import app.msime.android.data.backup.zip
import app.msime.android.settings.SettingsStore
import app.msime.android.skin.SkinDesign
import app.msime.android.skin.SkinLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncedSkinChoiceTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val settings get() = SettingsStore(context).raw()

    @Test
    fun aSyncedChoiceAppliesOnlyWhenThisDeviceHoldsThatSkin() {
        val library = SkinLibrary.of(context)
        library.save("本机", SkinDesign(accent = 1), "here")
        library.save("另一套", SkinDesign(accent = 2), "other")
        settings.edit()
            .putString("android.keyboard_skin_light", "design:here")
            .putString("android.keyboard_skin_dark", "design:here")
            .commit()
        val snapshot = zip(
            mapOf(
                "settings.json" to
                    """{"android.keyboard_skin_light":"design:gone","android.keyboard_skin_dark":"design:other"}"""
            )
        )

        val result = Backups.create(context, SecretsPort { emptyList() }).restore(snapshot, RestoreMode.SYNC)

        assertTrue(result is Restore.Done)
        assertEquals("design:here", settings.getString("android.keyboard_skin_light", null))
        assertEquals("design:other", settings.getString("android.keyboard_skin_dark", null))
    }
}

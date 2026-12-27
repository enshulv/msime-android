/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.theme

import app.msime.android.R
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import java.io.File
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EnglishFontTest {
    private val context = RuntimeEnvironment.getApplication()

    private fun chooseEnglishFont(name: String) {
        SettingsStore(context).setString(SettingKeys.AppearanceEnglishFont.STORAGE, "custom:$name")
    }

    private fun install(name: String) {
        val directory = File(context.filesDir, "fonts").apply { mkdirs() }
        context.resources.openRawResource(R.font.noto_sans_sc_medium).use { font ->
            File(directory, name).outputStream().use(font::copyTo)
        }
    }

    @Test
    fun theChosenEnglishFontReplacesTheBuiltInOne() {
        val builtIn = Fonts.regular(context)
        install("latin.ttf")

        chooseEnglishFont("latin.ttf")

        assertNotSame(builtIn, Fonts.regular(context))
    }

    @Test
    fun anEnglishFontThatIsGoneFallsBackToTheBuiltInFont() {
        val builtIn = Fonts.regular(context)

        chooseEnglishFont("removed.ttf")

        assertSame(builtIn, Fonts.regular(context))
    }
}

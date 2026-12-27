/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.theme

import android.graphics.Typeface
import android.graphics.fonts.FontFamily
import app.msime.android.R
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [RecordingFallbackBuilder::class])
class EnglishFontFallbackTest {
    private val context = RuntimeEnvironment.getApplication()

    @Before
    fun forget() {
        RecordingFallbackBuilder.chain.clear()
    }

    private fun size(resource: Int): Int = context.resources.openRawResource(resource).use { it.readBytes().size }

    private fun choose(storage: String, name: String, padding: Int) {
        val directory = File(context.filesDir, "fonts").apply { mkdirs() }
        val font = context.resources.openRawResource(R.font.noto_sans_sc_medium).use { it.readBytes() }
        File(directory, name).writeBytes(font + ByteArray(padding))
        SettingsStore(context).setString(storage, "custom:$name")
    }

    private fun asked(): List<Int> = RecordingFallbackBuilder.chain.map { it.getFont(0).buffer.capacity() }

    @Test
    fun whatTheEnglishFontLacksFallsBackToTheBuiltInChineseFont() {
        choose(SettingKeys.AppearanceEnglishFont.STORAGE, "latin-first.ttf", 4)

        Fonts.regular(context)

        val latin = size(R.font.noto_sans_sc_medium) + 4
        assertEquals(listOf(latin, size(R.font.noto_sans_sc_regular)), asked())
    }

    @Test
    fun whatTheEnglishFontLacksFallsBackToTheChosenChineseFontBeforeTheBuiltInOne() {
        choose(SettingKeys.AppearanceEnglishFont.STORAGE, "latin-second.ttf", 4)
        choose(SettingKeys.AppearanceFont.STORAGE, "chinese.ttf", 8)

        Fonts.regular(context)

        val latin = size(R.font.noto_sans_sc_medium) + 4
        val chinese = size(R.font.noto_sans_sc_medium) + 8
        assertEquals(listOf(latin, chinese, size(R.font.noto_sans_sc_regular)), asked())
    }
}

@Implements(Typeface.CustomFallbackBuilder::class)
class RecordingFallbackBuilder {
    @RealObject
    private lateinit var builder: Typeface.CustomFallbackBuilder

    @Implementation
    @Suppress("ktlint:standard:function-naming")
    fun __constructor__(family: FontFamily) {
        chain.add(family)
    }

    @Implementation
    fun addCustomFallback(family: FontFamily): Typeface.CustomFallbackBuilder {
        chain.add(family)
        return builder
    }

    @Implementation
    fun setSystemFallback(name: String): Typeface.CustomFallbackBuilder = builder

    @Implementation
    fun build(): Typeface = Typeface.MONOSPACE

    companion object {
        val chain = mutableListOf<FontFamily>()
    }
}

/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.skin.paint

import android.graphics.Bitmap
import android.graphics.Canvas
import app.msime.android.skin.SkinDesign
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SkinPreviewTest {
    @Test
    fun aPreviewShowsThePanelAndThreeRowsOfKeys() {
        val design = SkinDesign(background = 0x102030, keyBackground = 0xFF0000, keyForeground = 0xFF0000)
        val bitmap = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)

        SkinPreview(design, 1f).apply { setBounds(0, 0, 200, 100) }.draw(Canvas(bitmap))

        assertEquals(0xFF102030.toInt(), bitmap.getPixel(1, 1))
        val column = (0 until 100).map { bitmap.getPixel(14, it) == 0xFFFF0000.toInt() }
        assertEquals(3, column.zipWithNext().count { !it.first && it.second })
    }
}

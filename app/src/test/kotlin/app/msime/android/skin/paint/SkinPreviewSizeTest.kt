/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.skin.paint

import android.graphics.Bitmap
import app.msime.android.skin.SkinDesign
import app.msime.android.skin.SkinPhoto
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SkinPreviewSizeTest {
    @Test
    fun aPreviewNeverDecodesItsPhotoWiderThanAThousandPixels() {
        val out = ByteArrayOutputStream()
        Bitmap.createBitmap(4000, 400, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 80, out)
        val preview = SkinPreview(SkinDesign(photo = SkinPhoto(out.toByteArray())), 3f)

        preview.prepare(2960, 300)

        val picture = SkinPreview::class.java.getDeclaredField("picture").also { it.isAccessible = true }
            .get(preview) as Bitmap
        assertTrue("${picture.width}", picture.width in 1..1024)
    }
}

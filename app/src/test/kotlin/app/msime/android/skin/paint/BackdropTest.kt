/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.skin.paint

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import app.msime.android.skin.SkinDesign
import app.msime.android.skin.SkinPattern
import app.msime.android.skin.SkinPhoto
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BackdropTest {
    private val base = SkinDesign(background = 0x000000, accent = 0xFF0000, patternOpacity = 0.5)

    private fun painted(design: SkinDesign, width: Int = 200, height: Int = 100, density: Float = 4f): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Backdrop(design, density) { photo, _ -> SkinPhotos.decode(photo) }
            .apply { setBounds(0, 0, width, height) }
            .draw(Canvas(bitmap))
        return bitmap
    }

    private fun photo(width: Int, height: Int, format: Bitmap.CompressFormat = Bitmap.CompressFormat.PNG): SkinPhoto {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.BLUE)
        canvas.clipRect(0, 0, width / 2, height)
        canvas.drawColor(Color.GREEN)
        val out = ByteArrayOutputStream()
        bitmap.compress(format, 100, out)
        return SkinPhoto(out.toByteArray())
    }

    @Test
    fun thePlainBackgroundFillsTheBounds() {
        val bitmap = painted(base.copy(background = 0x123456))

        assertEquals(0xFF123456.toInt(), bitmap.getPixel(0, 0))
        assertEquals(0xFF123456.toInt(), bitmap.getPixel(199, 99))
    }

    @Test
    fun aGradientRunsDownOrAcross() {
        val down = painted(base.copy(gradientEnd = 0x0000FF))
        val across = painted(base.copy(gradientEnd = 0x0000FF, gradientHorizontal = true))

        assertTrue(Color.blue(down.getPixel(100, 1)) < 10)
        assertTrue(Color.blue(down.getPixel(100, 98)) > 245)
        assertTrue(Color.blue(down.getPixel(1, 50)) in 110..145)
        assertTrue(Color.blue(across.getPixel(1, 50)) < 10)
        assertTrue(Color.blue(across.getPixel(198, 50)) > 245)
    }

    @Test
    fun dotsSitOnASixteenDpGridFromTheTopLeft() {
        val bitmap = painted(base.copy(pattern = SkinPattern.DOTS))

        assertTrue(Color.red(bitmap.getPixel(35, 35)) in 120..135)
        assertTrue(Color.red(bitmap.getPixel(99, 35)) in 120..135)
        assertEquals(Color.BLACK, bitmap.getPixel(10, 10))
        assertEquals(Color.BLACK, bitmap.getPixel(67, 35))
    }

    @Test
    fun theGridRulesEveryTwentyDp() {
        val bitmap = painted(base.copy(pattern = SkinPattern.GRID))

        assertTrue(Color.red(bitmap.getPixel(80, 40)) > 100)
        assertTrue(Color.red(bitmap.getPixel(40, 80)) > 100)
        assertEquals(Color.BLACK, bitmap.getPixel(40, 40))
    }

    @Test
    fun wavesCrossThePanel() {
        val bitmap = painted(base.copy(pattern = SkinPattern.WAVES), 400, 400, 2f)
        val column = (0 until 400).map { Color.red(bitmap.getPixel(1, it)) > 100 }
        val crossings = column.zipWithNext().count { !it.first && it.second }

        assertTrue(crossings in 7..9)
    }

    @Test
    fun thePhotoCoversThePanelAndSlidesByItsPosition() {
        val design = base.copy(photo = photo(400, 100), photoShade = 0.0)

        assertEquals(Color.GREEN, painted(design.copy(photoPosition = 0.0)).getPixel(190, 50))
        assertEquals(Color.BLUE, painted(design.copy(photoPosition = 1.0)).getPixel(10, 50))
        assertEquals(Color.GREEN, painted(design).getPixel(50, 50))
        assertEquals(Color.BLUE, painted(design).getPixel(150, 50))
    }

    @Test
    fun theShadeDarkensThePhotoButThePatternStaysOnTop() {
        val design = base.copy(
            photo = photo(200, 100),
            photoShade = 0.5,
            gradientEnd = 0xFFFFFF,
            pattern = SkinPattern.GRID
        )
        val bitmap = painted(design)

        assertTrue(Color.green(bitmap.getPixel(50, 50)) in 120..135)
        assertEquals(0, Color.red(bitmap.getPixel(50, 50)))
        assertTrue(Color.red(bitmap.getPixel(80, 50)) > 100)
    }

    @Test
    fun aBrokenOrOversizedPhotoLeavesTheBackground() {
        val broken = SkinPhoto(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3))
        val huge = SkinPhoto(photo(4, 4).bytes.copyOf(512_001))

        assertNull(SkinPhotos.decode(broken))
        assertNull(SkinPhotos.decode(huge))
        assertNull(SkinPhotos.decode(SkinPhoto("BM not a listed format".toByteArray())))
        assertEquals(0xFF010203.toInt(), painted(base.copy(background = 0x010203, photo = broken)).getPixel(9, 9))
    }

    @Test
    fun aLargePhotoIsSampledDownByPowersOfTwo() {
        val decoded = checkNotNull(SkinPhotos.decode(photo(5000, 40)))

        assertEquals(1250, decoded.width)
        assertEquals(10, decoded.height)
        assertNotNull(SkinPhotos.decode(photo(64, 64, Bitmap.CompressFormat.JPEG)))
    }

    @Test
    fun theBaseColourStandsInWhileThePhotoIsDecodedElsewhere() {
        val queued = ArrayList<Runnable>()
        val executor = SkinPhotos.background
        SkinPhotos.background = Executor { queued.add(it) }
        var decoded = 0
        SkinPhotos.onDecode = { decoded++ }
        try {
            val design = base.copy(background = 0x010203, photo = photo(12, 6), photoShade = 0.0)
            val panel = Backdrop(design, 1f).apply { setBounds(0, 0, 200, 100) }
            val bitmap = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)

            panel.draw(Canvas(bitmap))
            assertEquals(0 to 0xFF010203.toInt(), decoded to bitmap.getPixel(9, 9))

            queued.forEach(Runnable::run)
            shadowOf(Looper.getMainLooper()).idle()
            panel.draw(Canvas(bitmap))
            assertEquals(1, decoded)
            assertNotEquals(0xFF010203.toInt(), bitmap.getPixel(9, 9))
        } finally {
            SkinPhotos.background = executor
            SkinPhotos.onDecode = {}
        }
    }

    @Test
    fun onlyTheLastPhotoIsHeldAndItIsDecodedOnce() {
        val executor = SkinPhotos.background
        SkinPhotos.background = Executor(Runnable::run)
        var decoded = 0
        SkinPhotos.onDecode = { decoded++ }
        fun asked(photo: SkinPhoto): Bitmap? {
            SkinPhotos.held(photo) {}
            shadowOf(Looper.getMainLooper()).idle()
            return SkinPhotos.held(photo) {}
        }
        try {
            val first = photo(8, 8)

            val kept = asked(first)

            assertNotNull(kept)
            assertSame(kept, asked(SkinPhoto(first.bytes.copyOf())))
            assertEquals(1, decoded)
            asked(photo(10, 10))
            assertTrue(kept !== asked(first))
            assertEquals(3, decoded)
        } finally {
            SkinPhotos.background = executor
            SkinPhotos.onDecode = {}
        }
    }

    @Test
    fun aPhotoWithTooManyPixelsIsNotDecoded() {
        val huge = photo(4100, 4100)

        assertFalse(SkinPhotos.shows(huge))
        assertNull(SkinPhotos.decode(huge))
        assertTrue(SkinPhotos.shows(photo(4000, 3000)))
    }

    @Test
    fun aSideThatIsNotAMultipleOfTheSampleStillDecodes() {
        for (side in listOf(4097, 8193, 8195)) {
            val decoded = SkinPhotos.decode(photo(side, 40, Bitmap.CompressFormat.JPEG))

            assertTrue("$side", decoded != null && decoded.width <= SkinPhotos.MAX_SIDE)
        }
    }

    @Test
    fun aPhotoThatArrivesAfterAnotherWasAskedForIsDropped() {
        val executor = SkinPhotos.background
        val queued = ArrayList<Runnable>()
        SkinPhotos.background = Executor { queued.add(it) }
        try {
            val first = photo(12, 6)
            val second = photo(14, 6)
            SkinPhotos.held(first) {}
            SkinPhotos.held(second) {}

            queued[0].run()
            shadowOf(Looper.getMainLooper()).idle()
            assertNull(SkinPhotos.held(second) {})
            assertEquals(2, queued.size)

            queued[1].run()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(14, SkinPhotos.held(second) {}?.width)
        } finally {
            SkinPhotos.background = executor
        }
    }

    @Test
    fun aPhotoNoLongerWornIsLetGo() {
        val executor = SkinPhotos.background
        SkinPhotos.background = Executor(Runnable::run)
        var decoded = 0
        SkinPhotos.onDecode = { decoded++ }
        try {
            val worn = photo(16, 6)
            fun ask() {
                SkinPhotos.held(worn) {}
                shadowOf(Looper.getMainLooper()).idle()
            }
            ask()
            SkinPhotos.keepOnly(worn)
            ask()
            assertEquals(1, decoded)

            SkinPhotos.keepOnly(null)
            ask()
            assertEquals(2, decoded)
        } finally {
            SkinPhotos.background = executor
            SkinPhotos.onDecode = {}
        }
    }
}

/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.skin.paint

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import app.msime.android.skin.KeyMaterial
import app.msime.android.skin.KeyShape
import app.msime.android.skin.SkinDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val DENSITY = 4f

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class KeyArtTest {
    private val cell = RectF(20f, 20f, 220f, 140f)
    private val red = 0xFF0000
    private val base = SkinDesign(keyBackground = red, accent = 0x00FF00, cornerRadius = 8.0)

    private fun painted(design: SkinDesign, face: KeyFace = KeyFace.letter(design)): Bitmap {
        val bitmap = Bitmap.createBitmap(240, 160, Bitmap.Config.ARGB_8888)
        KeyArt(design, DENSITY).draw(Canvas(bitmap), cell, face)
        return bitmap
    }

    private fun Bitmap.at(x: Int, y: Int) = getPixel(x, y)

    private fun alphaAt(bitmap: Bitmap, x: Int, y: Int) = Color.alpha(bitmap.at(x, y))

    @Test
    fun theFaceSitsOneDpInsideTheCell() {
        val bitmap = painted(base)

        assertEquals(RectF(24f, 24f, 216f, 136f), KeyArt(base, DENSITY).face(cell, RectF()))
        assertEquals(0, alphaAt(bitmap, 22, 80))
        assertEquals(Color.RED, bitmap.at(26, 80))
        assertEquals(Color.RED, bitmap.at(120, 80))
    }

    @Test
    fun eachShapeCutsItsOwnCornersAndSides() {
        val rounded = painted(base)
        val capsule = painted(base.copy(keyShape = KeyShape.CAPSULE))
        val ticket = painted(base.copy(keyShape = KeyShape.TICKET))
        val pebble = painted(base.copy(keyShape = KeyShape.PEBBLE))

        assertEquals(0, alphaAt(rounded, 27, 27))
        assertEquals(Color.RED, rounded.at(45, 27))
        assertEquals(0, alphaAt(capsule, 45, 30))
        assertEquals(Color.RED, capsule.at(27, 80))
        assertEquals(Color.RED, ticket.at(26, 26))
        assertEquals(0, alphaAt(ticket, 28, 80))
        assertEquals(0, alphaAt(pebble, 45, 27))
        assertEquals(Color.RED, pebble.at(27, 100))
    }

    @Test
    fun onlyTheLetterFaceTakesTheKeyOpacity() {
        val design = base.copy(keyOpacity = 0.5, actionBackground = 0x0000FF)

        assertEquals(128, alphaAt(painted(design), 120, 80))
        assertEquals(255, alphaAt(painted(design, KeyFace.function(design)), 120, 80))
        assertEquals(Color.BLUE, painted(design, KeyFace.action(design)).at(120, 80))
    }

    @Test
    fun raisedShowsAThreeDpSideBelowALitFace() {
        val bitmap = painted(base.copy(keyMaterial = KeyMaterial.RAISED))

        assertTrue(Color.red(bitmap.at(120, 130)) in 150..200)
        assertEquals(0, Color.green(bitmap.at(120, 130)))
        assertTrue(Color.green(bitmap.at(120, 26)) > 20)
        assertTrue(Color.red(bitmap.at(120, 73)) >= 253)
    }

    @Test
    fun glassShinesAtTheTopAndAcrossTheUpperLeftCorner() {
        val bitmap = painted(base.copy(keyMaterial = KeyMaterial.GLASS))

        assertTrue(Color.green(bitmap.at(180, 40)) in 36..48)
        assertTrue(Color.green(bitmap.at(45, 40)) > Color.green(bitmap.at(180, 40)) + 15)
        assertEquals(Color.RED, painted(base).at(45, 40))
    }

    @Test
    fun paperIsRuledEveryFourDp() {
        val bitmap = painted(base.copy(keyMaterial = KeyMaterial.PAPER))
        val column = (30..130).map { Color.red(bitmap.at(40, it)) }

        assertTrue(column.count { it < 250 } in 8..20)
        assertTrue(column.count { it == 255 } > 60)
    }

    @Test
    fun theBorderFollowsTheShapeInTheAccentOrItsOwnColour() {
        val accent = painted(base.copy(borderWidth = 2.0, keyShape = KeyShape.TICKET, keyOpacity = 0.25))
        val custom = painted(base.copy(borderWidth = 2.0, customBorderColor = 0x0000FF))

        assertEquals(Color.GREEN, accent.at(25, 26))
        assertEquals(Color.GREEN, accent.at(37, 80))
        assertEquals(Color.BLUE, custom.at(120, 25))
        assertNotEquals(Color.BLUE, custom.at(120, 40))
    }

    @Test
    fun aShadowValueChangesNothingOnTheKey() {
        assertTrue(painted(base.copy(shadow = 0.4)).sameAs(painted(base.copy(shadow = 0.0))))
    }

    @Test
    fun aFaceIsRenderedOnceForEachSizeAndColour() {
        val art = KeyArt(base, DENSITY)
        val canvas = Canvas(Bitmap.createBitmap(600, 200, Bitmap.Config.ARGB_8888))

        repeat(3) {
            art.draw(canvas, cell, KeyFace.letter(base))
            art.draw(canvas, RectF(220f, 20f, 420f, 140f), KeyFace.letter(base))
        }
        assertEquals(1, art.rendered)
        art.draw(canvas, cell, KeyFace.function(base.copy(keyBackground = 0x123456)))
        art.draw(canvas, RectF(0f, 0f, 300f, 140f), KeyFace.letter(base))
        assertEquals(3, art.rendered)
    }
}

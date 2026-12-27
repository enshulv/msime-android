/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.skin.paint

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import app.msime.android.skin.SkinDesign
import app.msime.android.skin.SkinPhoto
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val WIDTH = 200
private const val HEIGHT = 300
private const val ABOVE = 80
private const val BESIDE = 40

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SurfaceWindowTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val down = SkinDesign(background = 0x000000, gradientEnd = 0x0000FF)

    private class Redraws : Drawable.Callback {
        var count = 0

        override fun invalidateDrawable(who: Drawable) {
            count++
        }

        override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) = Unit

        override fun unscheduleDrawable(who: Drawable, what: Runnable) = Unit
    }

    private class Screen(val host: FrameLayout, val spacer: View, val panel: View) {
        fun laidOut() {
            host.measure(
                View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY)
            )
            host.layout(0, 0, WIDTH, HEIGHT)
        }

        fun drawn(): Bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888).also { host.draw(Canvas(it)) }
    }

    private fun screen(design: SkinDesign): Screen {
        val host = FrameLayout(context)
        host.background = Backdrop(design, 1f)
        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val spacer = View(context)
        val panel = View(context)
        SurfaceWindow.cover(panel, design)
        column.addView(spacer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ABOVE))
        column.addView(panel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 100))
        host.addView(
            column,
            FrameLayout.LayoutParams(WIDTH - BESIDE, ViewGroup.LayoutParams.MATCH_PARENT).apply {
                leftMargin = BESIDE
            }
        )
        return Screen(host, spacer, panel).also { it.laidOut() }
    }

    private fun surface(design: SkinDesign): Bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888).also {
        Backdrop(design, 1f).apply { setBounds(0, 0, WIDTH, HEIGHT) }.draw(Canvas(it))
    }

    private fun assertContinues(screen: Screen, top: Int, design: SkinDesign) {
        val drawn = screen.drawn()
        val whole = surface(design)
        for (x in listOf(BESIDE + 1, WIDTH - 2)) {
            for (y in listOf(top + 1, top + 98)) {
                val expected = Integer.toHexString(whole.getPixel(x, y))
                assertEquals("$x,$y", expected, Integer.toHexString(drawn.getPixel(x, y)))
            }
        }
    }

    @Test
    fun aPanelShowsThePartOfTheSurfaceItCovers() {
        val across = down.copy(gradientHorizontal = true)

        assertContinues(screen(down), ABOVE, down)
        assertContinues(screen(across), ABOVE, across)
    }

    @Test
    fun coveringAPanelAgainLeavesOneListenerOnIt() {
        val panel = View(context)

        repeat(3) { SurfaceWindow.cover(panel, down) }
        assertEquals(1, shadowOf(panel).onAttachStateChangeListeners.size)

        SurfaceWindow.uncover(panel)
        assertEquals(0, shadowOf(panel).onAttachStateChangeListeners.size)
    }

    @Test
    fun aPanelWithNoSurfaceBehindItPaintsItsOwnBounds() {
        val panel = View(context)
        SurfaceWindow.cover(panel, down)
        panel.layout(0, 0, 10, 100)
        val bitmap = Bitmap.createBitmap(10, 100, Bitmap.Config.ARGB_8888)

        panel.draw(Canvas(bitmap))

        assertTrue(Color.blue(bitmap.getPixel(5, 1)) < 10)
        assertTrue(Color.blue(bitmap.getPixel(5, 98)) > 245)
    }

    @Test
    fun aMovedPanelIsDrawnAgainBeforeTheNextFrame() {
        val screen = screen(down)
        Robolectric.buildActivity(Activity::class.java).setup().get().setContentView(screen.host)
        screen.laidOut()
        screen.drawn()
        val redraws = Redraws()
        screen.panel.background.callback = redraws
        screen.host.viewTreeObserver.dispatchOnPreDraw()
        assertEquals(0, redraws.count)

        screen.spacer.visibility = View.GONE
        screen.laidOut()
        screen.host.viewTreeObserver.dispatchOnPreDraw()

        assertTrue(redraws.count > 0)
        screen.panel.background.callback = screen.panel
        assertContinues(screen, 0, down)
    }

    @Test
    fun aPhotoThatArrivesLateDrawsThePanelAgain() {
        val red = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val bytes = ByteArrayOutputStream().also { red.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val screen = screen(SkinDesign(background = 0x000000, photo = SkinPhoto(bytes), photoShade = 0.0))
        val before = screen.drawn()
        val redraws = Redraws()
        screen.panel.background.callback = redraws
        var waited = 0
        while (redraws.count == 0 && waited++ < 200) {
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idle()
        }

        assertTrue(redraws.count > 0)
        assertNotEquals(Color.RED, before.getPixel(BESIDE + 1, ABOVE + 1))
        assertEquals(Color.RED, screen.drawn().getPixel(BESIDE + 1, ABOVE + 1))
    }
}

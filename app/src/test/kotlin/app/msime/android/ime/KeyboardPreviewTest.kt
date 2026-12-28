/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ScrollView
import app.msime.android.R
import app.msime.android.keyboard.CandidateView
import app.msime.android.keyboard.KeyboardView
import app.msime.android.keyboard.PreeditChip
import app.msime.android.settings.SettingPage
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.ui.SettingsPreview
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class KeyboardPreviewTest {
    private val application = RuntimeEnvironment.getApplication()
    private val stored = SettingsStore(application).raw()
    private lateinit var screen: SettingsActivity

    private fun open(page: SettingPage = SettingPage.APPEARANCE) {
        val intent = Intent(application, SettingsActivity::class.java)
            .putExtra(SettingsActivity.EXTRA_PAGE, page.name)
        screen = Robolectric.buildActivity(SettingsActivity::class.java, intent).setup().visible().get()
        idle()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun preview(): ViewGroup = screen.findViewById(R.id.settings_preview)

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(descendants(view.getChildAt(i)))
    }

    private inline fun <reified T : View> inPreview() = descendants(preview()).filterIsInstance<T>().single()

    private fun settle(width: Int = 1080, height: Int = 2000) {
        idle()
        val root = screen.window.decorView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
    }

    private class Recording(private val drawn: MutableList<String>) :
        Canvas(Bitmap.createBitmap(1080, 2000, Bitmap.Config.ARGB_8888)) {
        override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) {
            drawn.add("round $rect $rx ${paint.color} ${paint.style}")
        }

        override fun drawRoundRect(
            left: Float,
            top: Float,
            right: Float,
            bottom: Float,
            rx: Float,
            ry: Float,
            paint: Paint
        ) {
            drawn.add("round $left $top $right $bottom $rx ${paint.color}")
        }

        override fun drawRect(rect: RectF, paint: Paint) {
            drawn.add("rect $rect ${paint.color} ${paint.style}")
        }

        override fun drawRect(left: Float, top: Float, right: Float, bottom: Float, paint: Paint) {
            drawn.add("rect $left $top $right $bottom ${paint.color}")
        }

        override fun drawPath(path: Path, paint: Paint) {
            drawn.add("path ${paint.color} ${paint.style}")
        }

        override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
            drawn.add("text $text $x $y ${paint.textSize} ${paint.color}")
        }
    }

    private fun picture(): List<String> {
        settle()
        val drawn = mutableListOf("box ${preview().width} ${preview().height}")
        val canvas = Recording(drawn)
        for (view in listOf(inPreview<PreeditChip>(), inPreview<CandidateView>(), inPreview<KeyboardView>())) {
            drawn.add("view ${view.width} ${view.height}")
            view.draw(canvas)
        }
        return drawn
    }

    private fun show(pending: Map<String, Int>) = (preview() as SettingsPreview).show(pending)

    @Test
    fun theAppearancePageShowsARealKeyboardAboveTheScrollingSettings() {
        open()
        settle()
        assertEquals(View.VISIBLE, preview().visibility)
        assertTrue(preview().height > 0)
        assertFalse(generateSequence(preview().parent) { it.parent }.any { it is ScrollView })
        assertTrue(inPreview<KeyboardView>().isShown)
        assertEquals("shui'shan", inPreview<PreeditChip>().getText())
        assertTrue(inPreview<CandidateView>().candidates.size > 1)
    }

    @Test
    @Config(qualifiers = "+night")
    fun theDarkPreviewFollowsTheSystemWhateverThePagesUse() {
        stored.edit().putString("appearance.theme_settings", "light").commit()
        open()
        val followed = picture()
        stored.edit().putString("appearance.theme_mode", "dark").commit()
        show(emptyMap())
        assertEquals(picture(), followed)
        stored.edit().putString("appearance.theme_mode", "light").commit()
        show(emptyMap())
        assertNotEquals(followed, picture())
    }

    @Test
    fun otherPagesHaveNoPreview() {
        open(SettingPage.KEYBOARD)
        assertEquals(View.GONE, preview().visibility)
        assertNull(descendants(preview()).filterIsInstance<KeyboardView>().firstOrNull())
    }

    @Test
    fun everySliderChangesThePictureWhileHeldWithoutBeingWritten() {
        open()
        val changes = mapOf(
            "key_radius" to 20,
            "key_h_margin" to 6,
            "key_v_margin" to 6,
            "appearance.font_size" to 28,
            "android.candidate_bar_height" to 160,
            "keyboard_height_percent" to 45
        )
        for ((key, value) in changes) {
            show(emptyMap())
            val before = picture()
            show(emptyMap())
            assertEquals(key, before, picture())
            show(mapOf(key to value))
            assertNotEquals(key, before, picture())
            assertFalse(key, stored.contains(key))
        }
    }

    @Test
    fun everyOtherAppearanceChangeShowsOnceStored() {
        open()
        val changes = listOf<SharedPreferences.Editor.() -> Unit>(
            { putString("keyboard_theme", "nord_dark") },
            { putBoolean("key_border", true) },
            { putBoolean("key_border_stroke", true) },
            { putString("appearance.cand_text_color", "#FF0000") }
        )
        for (change in changes) {
            show(emptyMap())
            val before = picture()
            show(emptyMap())
            assertEquals(before, picture())
            stored.edit().apply(change).commit()
            show(emptyMap())
            assertNotEquals(before, picture())
        }
    }

    @Test
    fun itLeavesRoomForTheSlidersAndShrinksToFit() {
        open()
        for (height in listOf(2000, 1400, 1000)) {
            settle(height = height)
            val room = (preview().parent as View).height
            assertTrue("$height", preview().height <= room * 0.65f)
            assertTrue("$height", preview().height > 0)
        }
    }

    @Test
    fun itFoldsAwayWhenThereIsAlmostNoRoom() {
        open()
        settle(height = 500)
        assertEquals(0, preview().height)
    }

    @Test
    fun whileASliderIsHeldTheScreenBelowDoesNotMove() {
        open()
        settle()
        val held = preview().height
        show(mapOf("keyboard_height_percent" to 25))
        settle()
        assertEquals(held, preview().height)
    }

    @Test
    fun touchingItDoesNothing() {
        open()
        settle()
        val before = stored.all.toMap()
        var reached = false
        inPreview<KeyboardView>().setOnTouchListener { _, _ ->
            reached = true
            false
        }
        val x = preview().width / 2f
        val y = preview().height * 0.8f
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            assertTrue(preview().dispatchTouchEvent(MotionEvent.obtain(0, 0, action, x, y, 0)))
        }
        idle()
        assertFalse(reached)
        assertEquals(before, stored.all.toMap())
    }

    @Test
    fun aScreenReaderMeetsItAsOnePicture() {
        open()
        settle()
        val info = preview().createAccessibilityNodeInfo()
        assertEquals("键盘预览", info.contentDescription.toString())
        assertEquals(ImageView::class.java.name, info.className.toString())
        assertEquals(
            View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS,
            preview().getChildAt(0).importantForAccessibility
        )
        assertNotNull(info)
    }
}

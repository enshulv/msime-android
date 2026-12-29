/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.app.Activity
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import app.msime.android.R
import app.msime.android.settings.SettingKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

private val HEIGHT = SettingKeys.AndroidKeyboardHeightPercent.STORAGE
private val LIFT = SettingKeys.AndroidKeyboardBottomLift.STORAGE

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class KeyboardAdjustServiceTest {
    private fun View.all(): List<View> = listOf(this) +
        (this as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { g.getChildAt(it).all() } }.orEmpty()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun ServiceHarness.putOnScreen() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        activity.setContentView(rootView)
        idle()
    }

    private fun ServiceHarness.relayout() {
        rootView.requestLayout()
        idle()
    }

    private val ServiceHarness.overlay2: View get() = rootView.findViewById(R.id.keyboard_adjust)
    private val ServiceHarness.lift: View get() = rootView.findViewById(R.id.lift_space)
    private val ServiceHarness.keyHeight get() = keyboardView.height

    private fun ready(): ServiceHarness = ServiceHarness().also { it.putOnScreen() }

    private fun ServiceHarness.named(root: View, name: String): View =
        root.all().first { it.contentDescription?.toString()?.substringBefore('，') == name }

    private fun ServiceHarness.open() {
        openMenuPanel()
        named(menuPanel, "调整键盘").performClick()
        relayout()
    }

    private fun ServiceHarness.button(label: Int) {
        val text = application.getString(label)
        overlay2.all().first { (it as? android.widget.TextView)?.text?.toString() == text }.performClick()
        relayout()
    }

    private fun send(view: View, action: Int, y: Float) {
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(now, now, action, view.width / 2f, y, 0)
        view.dispatchTouchEvent(event)
        event.recycle()
    }

    private fun ServiceHarness.drag(fromTop: Boolean, up: Float) {
        val start = if (fromTop) 10f else overlay2.height - 10f
        send(overlay2, MotionEvent.ACTION_DOWN, start)
        send(overlay2, MotionEvent.ACTION_MOVE, start - up)
        send(overlay2, MotionEvent.ACTION_UP, start - up)
        relayout()
    }

    private fun stored(key: String) = settingsPreferences().getInt(key, 0)

    @Test
    fun draggingTheTopEdgeFollowsTheFingerAndIsKeptOnDone() {
        val harness = ready()
        val before = harness.keyHeight
        harness.open()
        assertTrue(harness.overlay2.isShown)
        harness.drag(fromTop = true, up = 40f)
        assertEquals(before + 40, harness.keyHeight)
        assertEquals(0, stored(HEIGHT))
        harness.button(R.string.toolbar_done)
        assertFalse(harness.overlay2.isShown)
        assertEquals((before + 40) * 100 / 800f, stored(HEIGHT).toFloat(), 0.6f)
        assertEquals(stored(HEIGHT) * 8, harness.keyHeight)
    }

    @Test
    fun theHeightStopsWhereTheSliderStops() {
        val harness = ready()
        harness.open()
        harness.drag(fromTop = true, up = 2000f)
        val tallest = harness.keyHeight
        harness.drag(fromTop = true, up = -2000f)
        assertTrue(harness.keyHeight in 1 until tallest)
        assertTrue(tallest < 800 / 2)
    }

    @Test
    fun draggingTheBottomRaisesTheKeyboardAtMostSixty() {
        val harness = ready()
        harness.open()
        harness.drag(fromTop = false, up = 30f)
        assertEquals(30, harness.lift.height)
        harness.drag(fromTop = false, up = 500f)
        assertEquals(60, harness.lift.height)
        assertEquals(0, stored(LIFT))
        harness.button(R.string.toolbar_done)
        assertEquals(60, stored(LIFT))
        assertEquals(60, harness.lift.height)
    }

    @Test
    fun restoringPutsBothBackToTheirDefaults() {
        settingsPreferences().edit().putInt(HEIGHT, 40).putInt(LIFT, 30).commit()
        val harness = ready()
        harness.open()
        harness.button(R.string.toolbar_restore)
        assertEquals(0, harness.lift.height)
        assertTrue(harness.keyHeight < 320)
        assertEquals(40, stored(HEIGHT))
        harness.button(R.string.toolbar_done)
        assertEquals(0, stored(HEIGHT))
        assertEquals(0, stored(LIFT))
    }

    private fun leaving(leave: (ServiceHarness) -> Unit) {
        val harness = ready()
        val before = harness.keyHeight
        harness.open()
        harness.drag(fromTop = true, up = 40f)
        harness.drag(fromTop = false, up = 30f)
        leave(harness)
        harness.relayout()
        assertEquals(View.GONE, harness.overlay2.visibility)
        assertEquals(before, harness.keyHeight)
        assertEquals(0, harness.lift.height)
        assertEquals(0, stored(HEIGHT))
        assertEquals(0, stored(LIFT))
    }

    @Test
    fun backThrowsAwayTheUnfinishedDrag() = leaving {
        val back = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)
        assertTrue(it.service.onKeyDown(KeyEvent.KEYCODE_BACK, back))
    }

    @Test
    fun puttingTheKeyboardAwayThrowsAwayTheUnfinishedDrag() = leaving { it.service.onFinishInputView(true) }

    @Test
    fun anotherFieldThrowsAwayTheUnfinishedDrag() = leaving { it.enterField(android.text.InputType.TYPE_CLASS_TEXT) }

    @Test
    fun noKeyIsTypedWhileAdjusting() {
        val harness = ready()
        harness.open()
        val y = harness.overlay2.height * 0.7f
        send(harness.rootView, MotionEvent.ACTION_DOWN, y)
        send(harness.rootView, MotionEvent.ACTION_UP, y)
        idle()
        assertTrue(harness.edits.isEmpty())
        assertFalse(harness.engine.composing())
    }

    @Test
    fun theRaisedSpaceSwallowsTouches() {
        settingsPreferences().edit().putInt(LIFT, 40).commit()
        val harness = ready()
        assertEquals(40, harness.lift.height)
        assertTrue(harness.lift.isClickable)
        val y = (harness.rootView.height - harness.rootView.paddingBottom - 20).toFloat()
        send(harness.rootView, MotionEvent.ACTION_DOWN, y)
        send(harness.rootView, MotionEvent.ACTION_UP, y)
        idle()
        assertTrue(harness.edits.isEmpty())
        assertFalse(harness.engine.composing())
    }

    @Test
    fun itWaitsUntilWhatIsBeingTypedIsDone() {
        val harness = ready()
        harness.type("ni")
        harness.open()
        assertFalse(harness.overlay2.isShown)
        assertTrue(harness.engine.composing())
        assertEquals("先上屏或清掉正在输入的内容，再调整键盘", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun aScreenReaderNudgesTheEdges() {
        val harness = ready()
        val before = harness.keyHeight
        harness.open()
        harness.named(harness.overlay2, "键盘高度")
            .performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null)
        harness.named(harness.overlay2, "底部抬高")
            .performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null)
        harness.relayout()
        assertEquals(before + 8, harness.keyHeight)
        assertEquals(8, harness.lift.height)
    }

    @Test
    fun theToolbarButtonOpensItToo() {
        settingsPreferences().edit().putString(SettingKeys.AndroidToolbarItems.STORAGE, "resize").commit()
        val harness = ready()
        harness.named(harness.rootView, "调整键盘").performClick()
        harness.relayout()
        assertTrue(harness.overlay2.isShown)
    }

    @Test
    @Config(qualifiers = "zh-rCN-w800dp-h360dp-land-mdpi")
    fun raisedAndTallInLandscapeItStaysWithinTwoThirdsOfTheScreen() {
        settingsPreferences().edit().putInt(HEIGHT, 55).putInt(LIFT, 60).commit()
        val harness = ready()
        val column = harness.rootView.findViewById<View>(R.id.panel_root)
        val limit = RuntimeEnvironment.getApplication().resources.displayMetrics.heightPixels * 2 / 3
        assertTrue(harness.lift.height < 60)
        assertTrue(column.height + harness.rootView.paddingBottom <= maxOf(limit, column.height - harness.lift.height))
        assertTrue(harness.lift.height == 0 || column.height + harness.rootView.paddingBottom <= limit)
    }
}

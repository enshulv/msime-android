/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.AudioManager
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.input.InputFeedbacks
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val WIDTH = 1080
private const val LONG_PRESS_MS = 600L

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi", shadows = [SoundRecorder::class])
class CandidateSoundTest {
    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }
    private val picked = ArrayList<Int>()
    private val words = List(12) { MsimeEngine.Candidate("词$it", "", "test", it) }
    private val oneKey = listOf(AudioManager.FX_KEYPRESS_STANDARD)

    @After
    fun forgetSounds() = SoundRecorder.played.clear()

    private fun sounds(mode: Int) {
        SettingsStore(context).setInt(SettingKeys.AndroidSoundMode.STORAGE, mode)
        InputFeedbacks.init(context)
    }

    private fun <T : View> T.sized(height: Int): T {
        measure(
            View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        layout(0, 0, measuredWidth, measuredHeight)
        return this
    }

    private fun strip() = CandidateView(context).sized(137).also {
        it.setListener(object : CandidateView.Listener {
            override fun onCandidateSelected(indexInAll: Int) {
                picked.add(indexInAll)
            }

            override fun onCandidateLongPress(indexInAll: Int, text: String, rawX: Float, rawY: Float) = Unit

            override fun onExpand() = Unit
        })
        it.setCandidates("ci", words)
    }

    private fun View.touch(vararg steps: Pair<Int, Float>, held: Long = 0, y: Float = 70f) {
        draw(Canvas(Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)))
        for ((action, x) in steps) {
            val event = MotionEvent.obtain(0, 0, action, x, y, 0)
            dispatchTouchEvent(event)
            event.recycle()
            if (action == MotionEvent.ACTION_DOWN) {
                shadowOf(Looper.getMainLooper()).idleFor(held, TimeUnit.MILLISECONDS)
            }
        }
    }

    private fun View.tap(y: Float = 70f) = touch(MotionEvent.ACTION_DOWN to 60f, MotionEvent.ACTION_UP to 60f, y = y)

    @Test
    fun aTappedCandidateSoundsLikeAKey() {
        sounds(SettingsStore.FEEDBACK_ENABLED)
        strip().tap()
        assertEquals(listOf(0), picked)
        assertEquals(oneKey, SoundRecorder.played)
    }

    @Test
    fun aCandidateInTheExpandedListSoundsToo() {
        sounds(SettingsStore.FEEDBACK_ENABLED)
        val view = ExpandedCandidateView(context)
        view.setCandidates(words)
        view.sized(693).tap(y = 200f)
        assertEquals(oneKey, SoundRecorder.played)
    }

    @Test
    fun aSilentKeyboardKeepsItsCandidatesSilent() {
        sounds(SettingsStore.FEEDBACK_DISABLED)
        strip().tap()
        assertEquals(listOf(0), picked)
        assertEquals(emptyList<Int>(), SoundRecorder.played)
    }

    @Test
    fun draggingAndHoldingMakeNoSound() {
        sounds(SettingsStore.FEEDBACK_ENABLED)
        strip().touch(
            MotionEvent.ACTION_DOWN to 900f,
            MotionEvent.ACTION_MOVE to 500f,
            MotionEvent.ACTION_UP to 200f
        )
        strip().touch(MotionEvent.ACTION_DOWN to 60f, MotionEvent.ACTION_UP to 60f, held = LONG_PRESS_MS)
        assertEquals(emptyList<Int>(), picked)
        assertEquals(emptyList<Int>(), SoundRecorder.played)
    }
}

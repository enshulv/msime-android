package app.msime.android.keyboard

import android.media.AudioManager
import android.os.Vibrator
import android.view.MotionEvent
import android.view.View
import app.msime.android.input.InputFeedbacks
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAudioManager

@Implements(AudioManager::class)
class SoundRecorder : ShadowAudioManager() {
    @Implementation
    fun playSoundEffect(effectType: Int, volume: Float) {
        played.add(effectType)
    }

    companion object {
        val played = mutableListOf<Int>()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi", shadows = [SoundRecorder::class])
class KeyFeedbackTest {
    private companion object {
        const val VIBRATE_MS = 23
    }

    private val context = RuntimeEnvironment.getApplication()

    private fun vibratedFor() = shadowOf(context.getSystemService(Vibrator::class.java)).milliseconds

    @After
    fun forgetSounds() = SoundRecorder.played.clear()

    private fun keyboard(feedback: Int): KeyboardView {
        val settings = SettingsStore(context)
        settings.setInt(SettingKeys.AndroidSoundMode.STORAGE, feedback)
        settings.setInt(SettingKeys.AndroidHapticMode.STORAGE, feedback)
        settings.setInt(SettingKeys.AndroidVibrateMs.STORAGE, VIBRATE_MS)
        InputFeedbacks.init(context)
        return KeyboardView(context).apply {
            setLayout(KeyboardLayout.QWERTY)
            measure(
                View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            layout(0, 0, measuredWidth, measuredHeight)
        }
    }

    private fun KeyboardView.tap() {
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(0, 0, action, width / 2f, height / 3f, 0)
            onTouchEvent(event)
            event.recycle()
        }
    }

    @Test
    fun pressingAKeyMakesASoundAndATap() {
        val keyboard = keyboard(SettingsStore.FEEDBACK_ENABLED)

        keyboard.tap()

        assertEquals(listOf(AudioManager.FX_KEYPRESS_STANDARD), SoundRecorder.played)
        assertEquals(VIBRATE_MS.toLong(), vibratedFor())
    }

    @Test
    fun aKeyIsSilentAndStillWithFeedbackTurnedOff() {
        val keyboard = keyboard(SettingsStore.FEEDBACK_DISABLED)

        keyboard.tap()

        assertEquals(emptyList<Int>(), SoundRecorder.played)
        assertEquals(0L, vibratedFor())
    }
}

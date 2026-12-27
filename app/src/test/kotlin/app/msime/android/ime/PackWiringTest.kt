package app.msime.android.ime

import android.media.SoundPool
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.KeyboardView
import app.msime.android.packs.PackKind
import app.msime.android.packs.PackStore
import app.msime.android.packs.soundManifest
import app.msime.android.packs.wave
import app.msime.android.service.ServiceHarness
import app.msime.android.service.application
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

@Implements(SoundPool::class)
class HeardSoundPool {
    private val loaded = mutableListOf<String>()

    @Implementation
    fun load(path: String, priority: Int): Int {
        loaded.add(File(path).name)
        return loaded.size
    }

    @Implementation
    fun play(soundID: Int, left: Float, right: Float, priority: Int, loop: Int, rate: Float): Int {
        played.add(loaded[soundID - 1])
        return 1
    }

    @Implementation
    fun release() {
        released++
    }

    companion object {
        val played = mutableListOf<String>()
        var released = 0
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [HeardSoundPool::class])
class PackWiringTest {
    private val store = PackStore.at(application.filesDir)

    @Before
    fun chooseAPack() {
        HeardSoundPool.played.clear()
        HeardSoundPool.released = 0
        val directory = File(application.filesDir, "packs/sound/tap").apply { mkdirs() }
        File(directory, "plugin.toml").writeText(soundManifest())
        File(directory, "key.wav").writeBytes(wave())
        assertTrue(store.setEnabled(PackKind.SOUND, "tap", true))
        SettingsStore(application).setInt(SettingKeys.AndroidSoundMode.STORAGE, SettingsStore.FEEDBACK_ENABLED)
    }

    private fun started(): ServiceHarness {
        val keyboard = ServiceHarness()
        keyboard.service.onStartInputView(EditorInfo(), false)
        awaitPacks()
        return keyboard
    }

    private fun KeyboardView.press(wanted: KeyAction) {
        fun field(name: String): Any? = KeyboardView::class.java.getDeclaredField(name)
            .also { it.isAccessible = true }
            .get(this)
        measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        layout(0, 0, measuredWidth, measuredHeight)
        val rects = field("keyRects") as List<*>
        (field("rows") as List<*>).forEachIndexed { r, row ->
            (row as List<*>).forEachIndexed { c, key ->
                if ((key as KeyboardLayouts.Key).action == wanted) {
                    val at = (rects[r] as List<*>)[c] as android.graphics.RectF
                    for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                        val event = MotionEvent.obtain(0, 0, action, at.centerX(), at.centerY(), 0)
                        onTouchEvent(event)
                        event.recycle()
                    }
                    return
                }
            }
        }
        error("no key $wanted")
    }

    @Test
    fun aKeyPressedOnTheKeyboardSoundsTheChosenPack() {
        val keyboard = started()

        keyboard.keyboardView.press(KeyAction.Delete)

        assertEquals(listOf("key.wav"), HeardSoundPool.played)
    }

    @Test
    fun stoppingTheKeyboardLetsTheSamplesGo() {
        val keyboard = started()
        assertEquals(0, HeardSoundPool.released)

        keyboard.stop()

        assertEquals(1, HeardSoundPool.released)
    }
}

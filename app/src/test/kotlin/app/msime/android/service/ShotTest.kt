package app.msime.android.service

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import app.msime.android.keyboard.KeyAction
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class ShotTest {
    private fun ServiceHarness.shot(name: String, width: Int) {
        shadowOf(Looper.getMainLooper()).idle()
        val root = rootView
        repeat(2) {
            root.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        }
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        val small = Bitmap.createScaledBitmap(bitmap, root.width / 2, root.height / 2, true)
        File("/tmp/shots").mkdirs()
        File("/tmp/shots/$name.png").outputStream().use { small.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun ServiceHarness.letters(text: String) = text.forEach { press(KeyAction.Letter(it)) }

    @Test
    fun shortWord() = ServiceHarness().run {
        letters("nihao")
        shot("short", 1080)
    }

    @Test
    fun longSentence() = ServiceHarness().run {
        letters("jintiantianqihenhaowomenyiqiqugongyuansanburanhouzaiquchihuoguo")
        shot("long", 1080)
        openExpanded()
        shot("expanded", 1080)
    }

    @Test
    fun nineKey() {
        settingsPreferences().edit().putInt("keyboard_type", 1).commit()
        ServiceHarness().run {
            "64426".forEach { press(KeyAction.Digit(it)) }
            shot("nine", 1080)
        }
    }

    @Test
    @Config(qualifiers = "zh-rCN-w891dp-h411dp-land-420dpi")
    fun landscape() = ServiceHarness().run {
        letters("nihao")
        shot("landscape", 2340)
    }

    private fun ServiceHarness.openExpanded() {
        keys.onExpand()
    }
}

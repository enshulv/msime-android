package app.msime.android.service

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.Base64
import android.view.View
import app.msime.android.keyboard.KeyAction
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import java.io.ByteArrayOutputStream
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h914dp-420dpi")
class ZzLookShotTest {
    private fun shoot(name: String, width: Int = 1080, height: Int = 2400, typing: ServiceHarness.() -> Unit) {
        val harness = ServiceHarness()
        Robolectric.buildActivity(Activity::class.java).setup().get().setContentView(harness.rootView)
        harness.typing()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val root = harness.rootView
        repeat(2) {
            root.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.AT_MOST)
            )
            root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        }
        val full = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(full))
        val small = Bitmap.createScaledBitmap(full, root.width / 2, root.height / 2, true)
        val bytes = ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        println("SHOT $name ${Base64.encodeToString(bytes, Base64.NO_WRAP)}")
        harness.retire()
    }

    @Test
    fun quanpin() = shoot("quanpin") { type("nihao") }

    @Test
    fun idle() = shoot("idle") {}

    @Test
    @Config(qualifiers = "+night")
    fun dark() = shoot("dark") { type("nihao") }

    @Test
    @Config(qualifiers = "zh-rCN-w914dp-h411dp-land-420dpi")
    fun landscape() = shoot("landscape", 2400, 1080) { type("nihao") }

    @Test
    fun shuangpin() {
        settingsPreferences().edit().putInt("chinese_scheme", 1).putInt("shuangpin_scheme", 0).commit()
        shoot("shuangpin") { type("nihc") }
    }

    @Test
    fun nine() {
        settingsPreferences().edit()
            .putInt(SettingKeys.AndroidKeyboardType.STORAGE, SettingsStore.KEYBOARD_9)
            .commit()
        shoot("nine") { "64426".forEach { press(KeyAction.Digit(it)) } }
    }

    @Test
    fun english() = shoot("english") {
        press(KeyAction.Language)
        type("hel")
    }

    @Test
    fun onehanded() {
        settingsPreferences().edit().putString(SettingKeys.AndroidOneHanded.STORAGE, "right").commit()
        shoot("onehanded") { type("nihao") }
    }
}

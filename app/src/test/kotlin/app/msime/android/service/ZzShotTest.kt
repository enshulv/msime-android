package app.msime.android.service

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import app.msime.android.keyboard.KeyAction
import java.io.ByteArrayOutputStream
import java.util.Base64
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ZzShotTest {
    private fun shot(name: String, nine: Boolean = false, combined: Boolean = false, act: ServiceHarness.() -> Unit = {}) {
        val preferences = settingsPreferences().edit().clear()
        if (nine) preferences.putInt("keyboard_type", 1)
        if (combined) preferences.putString("android.symbol_number_keys", "combined")
        preferences.commit()
        val harness = ServiceHarness()
        harness.act()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val root = harness.rootView
        val width = application.resources.displayMetrics.widthPixels
        repeat(2) {
            root.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            root.layout(0, 0, root.measuredWidth, root.measuredHeight)
            shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(0xFF808080.toInt())
        root.draw(Canvas(bitmap))
        val small = Bitmap.createScaledBitmap(bitmap, root.width / 2, root.height / 2, true)
        val bytes = ByteArrayOutputStream()
        small.compress(Bitmap.CompressFormat.PNG, 100, bytes)
        println("SHOT $name ${Base64.getEncoder().encodeToString(bytes.toByteArray())}")
        harness.retire()
    }

    @Test
    fun light() {
        shot("26-light")
        shot("nine-light", nine = true)
        shot("26-combined-light", combined = true)
        shot("nine-combined-light", nine = true, combined = true)
        shot("grid-light") { press(KeyAction.NumberGrid) }
        shot("page-light", combined = true) { press(KeyAction.NumberPage) }
        shot("panel-light") { press(KeyAction.Symbols) }
    }

    @Test
    fun dark() {
        RuntimeEnvironment.setQualifiers("+night")
        shot("26-dark")
        shot("nine-dark", nine = true)
        shot("grid-dark") { press(KeyAction.NumberGrid) }
        shot("page-dark", combined = true) { press(KeyAction.NumberPage) }
        shot("panel-dark") { press(KeyAction.Symbols) }
    }

    @Test
    fun bigfont() {
        RuntimeEnvironment.setFontScale(1.6f)
        shot("26-bigfont")
        shot("nine-bigfont", nine = true)
        shot("grid-bigfont") { press(KeyAction.NumberGrid) }
        shot("page-bigfont", combined = true) { press(KeyAction.NumberPage) }
        shot("panel-bigfont") { press(KeyAction.Symbols) }
    }

    @Test
    fun landscape() {
        RuntimeEnvironment.setQualifiers("+w891dp-h411dp-land")
        shot("26-land")
        shot("nine-land", nine = true)
        shot("grid-land") { press(KeyAction.NumberGrid) }
        shot("page-land", combined = true) { press(KeyAction.NumberPage) }
        shot("panel-land") { press(KeyAction.Symbols) }
    }
}

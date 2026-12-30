package app.msime.android.service

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import app.msime.android.editor.Editors
import app.msime.android.keyboard.KeyAction
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import java.io.File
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
class LookShotsTest {
    private fun ServiceHarness.shot(name: String) {
        shadowOf(Looper.getMainLooper()).idle()
        val root = rootView
        if (root.parent == null) {
            Robolectric.buildActivity(Activity::class.java).setup().get().addContentView(
                root,
                ViewGroup.LayoutParams(1080, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
        }
        repeat(2) {
            root.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            root.layout(0, 0, root.measuredWidth, root.measuredHeight)
            shadowOf(Looper.getMainLooper()).idle()
        }
        shadowOf(Looper.getMainLooper()).idle()
        root.viewTreeObserver.dispatchOnPreDraw()
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        val out = File("build/shots/$name.png")
        out.parentFile!!.mkdirs()
        out.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun typing(tone: String) {
        val harness = ServiceHarness(editor = Editors.direct())
        harness.shot("$tone-idle")
        harness.type("nihao")
        harness.shot("$tone-typing")
    }

    private fun symbols(tone: String) {
        val harness = ServiceHarness(editor = Editors.direct())
        harness.shot("$tone-before")
        harness.press(KeyAction.Symbols)
        harness.shot("$tone-symbols-zh")
        harness.press(KeyAction.ModeLetters)
        val english = ServiceHarness(editor = Editors.direct())
        english.press(KeyAction.Language)
        english.shot("$tone-english")
        english.press(KeyAction.Symbols)
        english.shot("$tone-symbols-en")
    }

    private fun nine(tone: String) {
        SettingsStore(application).raw().edit()
            .putInt(SettingKeys.AndroidKeyboardType.STORAGE, SettingsStore.KEYBOARD_9).commit()
        val harness = ServiceHarness(editor = Editors.direct())
        harness.shot("$tone-nine")
    }

    private fun shift(tone: String) {
        val harness = ServiceHarness(editor = Editors.direct())
        harness.press(KeyAction.Language)
        harness.shot("$tone-shift-off")
        harness.press(KeyAction.Shift)
        harness.shot("$tone-shift-once")
        harness.press(KeyAction.Shift)
        harness.shot("$tone-shift-locked")
    }

    @Test
    fun lightShift() = shift("light")

    @Test
    fun lightTyping() = typing("light")

    @Test
    fun lightSymbols() = symbols("light")

    @Test
    fun lightNine() = nine("light")

    @Test
    @Config(qualifiers = "+night")
    fun darkTyping() = typing("dark")

    @Test
    @Config(qualifiers = "+night")
    fun darkSymbols() = symbols("dark")

    @Test
    @Config(qualifiers = "+night")
    fun darkNine() = nine("dark")

    @Test
    @Config(qualifiers = "+land")
    fun sidewaysSymbols() = symbols("land")
}

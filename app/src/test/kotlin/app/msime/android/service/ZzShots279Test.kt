package app.msime.android.service

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import app.msime.android.editor.Editors
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.KeyboardView
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ZzShots279Test {
    private fun idle(millis: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS)

    private fun ready(text: String): ServiceHarness {
        val harness = ServiceHarness(editor = Editors.direct(text))
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        activity.setContentView(harness.rootView)
        idle()
        return harness
    }

    private fun ServiceHarness.layout() {
        val view = rootView
        val width = view.resources.displayMetrics.widthPixels
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        view.layout(0, 0, width, view.measuredHeight)
    }

    private fun ServiceHarness.shot(name: String) {
        layout()
        idle()
        layout()
        val view = rootView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val small = Bitmap.createScaledBitmap(bitmap, view.width / 2, view.height / 2, true)
        val file = File("build/shots/$name.png").also { it.parentFile!!.mkdirs() }
        file.outputStream().use { small.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("PNG $name " + java.util.Base64.getEncoder().encodeToString(file.readBytes()))
    }

    private fun delete(view: KeyboardView): RectF {
        fun read(name: String) =
            KeyboardView::class.java.getDeclaredField(name).also { it.isAccessible = true }.get(view)
        val rows = (read("rows") as List<*>).map { it as List<*> }
        val row = rows.indexOfFirst { line -> line.any { (it as KeyboardLayouts.Key).action == KeyAction.Delete } }
        val column = rows[row].indexOfFirst { (it as KeyboardLayouts.Key).action == KeyAction.Delete }
        return ((read("keyRects") as List<*>)[row] as List<*>)[column] as RectF
    }

    private fun ServiceHarness.touch(action: Int, dy: Float) {
        val key = delete(keyboardView)
        val scale = keyboardView.resources.displayMetrics.density
        val event = MotionEvent.obtain(0, 0, action, key.centerX(), key.centerY() + dy * scale, 0)
        keyboardView.onTouchEvent(event)
        event.recycle()
    }

    private fun ServiceHarness.swipe(dy: Float) {
        touch(MotionEvent.ACTION_DOWN, 0f)
        touch(MotionEvent.ACTION_MOVE, dy)
        touch(MotionEvent.ACTION_UP, dy)
        idle()
    }

    private fun ServiceHarness.holding(tag: String) {
        layout()
        touch(MotionEvent.ACTION_DOWN, 0f)
        idle(450)
        shot(tag)
    }

    private fun set(tag: String) {
        ready("今天天气不错").run {
            holding("$tag-clear")
            touch(MotionEvent.ACTION_UP, 0f)
        }
        ready("今天天气不错").run {
            layout()
            swipe(-60f)
            holding("$tag-undo")
            touch(MotionEvent.ACTION_MOVE, 30f)
            shot("$tag-undo-armed")
            touch(MotionEvent.ACTION_UP, 30f)
        }
        ready("今天天气不错").run {
            layout()
            type("nihao")
            swipe(-60f)
            holding("$tag-both")
            touch(MotionEvent.ACTION_UP, 0f)
        }
    }

    @Test
    fun light() = set("light")

    @Test
    @Config(qualifiers = "+night")
    fun dark() = set("dark")

    @Test
    @Config(qualifiers = "zh-rCN-w800dp-h360dp-land-xhdpi")
    fun land() = set("land")

    @Test
    fun bigfont() {
        RuntimeEnvironment.setFontScale(1.6f)
        set("bigfont")
    }
}

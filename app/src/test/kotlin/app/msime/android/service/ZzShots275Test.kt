package app.msime.android.service

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import app.msime.android.R
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ZzShots275Test {
    private fun View.all(): List<View> = listOf(this) +
        (this as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { g.getChildAt(it).all() } }.orEmpty()

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun ready(): ServiceHarness {
        val harness = ServiceHarness()
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        activity.setContentView(harness.rootView)
        idle()
        return harness
    }

    private fun ServiceHarness.tap(root: View, name: String) {
        root.all().first { it.contentDescription?.toString()?.substringBefore('，') == name }.performClick()
        rootView.requestLayout()
        idle()
    }

    private fun ServiceHarness.shot(name: String) {
        val view = rootView
        val width = view.resources.displayMetrics.widthPixels
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        view.layout(0, 0, width, view.measuredHeight)
        val bitmap = Bitmap.createBitmap(width, view.measuredHeight, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val small = Bitmap.createScaledBitmap(bitmap, width / 2, view.measuredHeight / 2, true)
        val file = File("build/shots/$name.png").also { it.parentFile!!.mkdirs() }
        file.outputStream().use { small.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("PNG $name " + java.util.Base64.getEncoder().encodeToString(file.readBytes()))
    }

    private fun drag(view: View, fromTop: Boolean, up: Float) {
        val start = if (fromTop) 10f else view.height - 10f
        val now = SystemClock.uptimeMillis()
        listOf(
            MotionEvent.ACTION_DOWN to start,
            MotionEvent.ACTION_MOVE to start - up,
            MotionEvent.ACTION_UP to start - up
        )
            .forEach { (action, y) ->
                val event = MotionEvent.obtain(now, now, action, view.width / 2f, y, 0)
                view.dispatchTouchEvent(event)
                event.recycle()
            }
    }

    private fun set(tag: String) {
        ready().run {
            openMenuPanel()
            rootView.requestLayout()
            idle()
            shot("$tag-menu")
            tap(menuPanel, "切换键盘")
            shot("$tag-switch")
        }
        ready().run {
            openMenuPanel()
            tap(menuPanel, "调整键盘")
            shot("$tag-adjust")
            val overlay = rootView.findViewById<View>(R.id.keyboard_adjust)
            drag(overlay, true, 3000f)
            shot("$tag-tallest")
            drag(overlay, true, -3000f)
            shot("$tag-shortest")
            drag(overlay, true, 3000f)
            drag(overlay, false, 3000f)
            shot("$tag-raised")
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
}

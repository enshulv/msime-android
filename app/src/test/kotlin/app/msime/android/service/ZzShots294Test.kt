package app.msime.android.service

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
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
class ZzShots294Test {
    private fun idle() = shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS)

    private fun shot(name: String) {
        val harness = ServiceHarness()
        val activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        activity.setContentView(harness.rootView)
        idle()
        harness.service.featureRegistry.holdSpace()
        harness.service.featureRegistry.releaseSpace(false)
        val view = harness.rootView
        val width = view.resources.displayMetrics.widthPixels
        repeat(2) {
            view.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            view.layout(0, 0, width, view.measuredHeight)
            idle()
        }
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val small = Bitmap.createScaledBitmap(bitmap, view.width / 2, view.height / 2, true)
        val file = File("build/shots/$name.png").also { it.parentFile!!.mkdirs() }
        file.outputStream().use { small.compress(Bitmap.CompressFormat.PNG, 100, it) }
        println("PNG294 $name " + java.util.Base64.getEncoder().encodeToString(file.readBytes()))
    }

    @Test
    fun light() = shot("light")

    @Test
    @Config(qualifiers = "+night")
    fun dark() = shot("dark")

    @Test
    @Config(qualifiers = "zh-rCN-w800dp-h360dp-land-xhdpi")
    fun land() = shot("land")

    @Test
    fun bigfont() {
        RuntimeEnvironment.setFontScale(1.6f)
        shot("bigfont")
    }
}

package app.msime.android.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import app.msime.android.settings.CustomSchemeChoice
import app.msime.android.settings.HelpcodeUse
import app.msime.android.settings.SettingsStore
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class TmpShotTest {
    private fun shot(name: String) {
        val store = SettingsStore(RuntimeEnvironment.getApplication())
        CustomSchemeChoice(store).useTable(HelpcodeUse.QUANPIN, "jiajia")
        CustomSchemeChoice(store).useTable(HelpcodeUse.SHUANGPIN, "shouyouplus")
        val activity = Robolectric.buildActivity(HelpcodeTablesActivity::class.java).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val view: View = activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val target = File("build/shots/$name.png").apply { parentFile?.mkdirs() }
        target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test @Config(qualifiers = "zh-rCN-w360dp-h740dp-xhdpi")
    fun light() = shot("light")

    @Test @Config(qualifiers = "zh-rCN-w360dp-h740dp-night-xhdpi")
    fun dark() = shot("dark")

    @Test @Config(qualifiers = "zh-rCN-w360dp-h740dp-xhdpi", fontScale = 1.6f)
    fun bigfont() = shot("bigfont")

    @Test @Config(qualifiers = "en-rUS-w740dp-h360dp-land-xhdpi")
    fun land() = shot("land-en")
}

package app.msime.android.home

import android.content.Context
import android.graphics.Color
import app.msime.android.theme.Design
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LightAvatarTest {
    @Test
    fun lightAvatarDrawsLogoOnWhitePlate() {
        val context = RuntimeEnvironment.getApplication()
        val avatar = LightAvatar(context, Design.colors(context))
        assertEquals(Color.WHITE, avatar.plateColor)
        val expected = (36f * context.resources.displayMetrics.density).roundToInt()
        assertEquals(expected, avatar.intrinsicWidth)
        assertEquals(expected, avatar.intrinsicHeight)
    }
}

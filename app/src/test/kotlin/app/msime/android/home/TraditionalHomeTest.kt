package app.msime.android.home

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.service.settingsPreferences
import app.msime.android.settings.ScriptDisplay
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class TraditionalHomeTest {
    @After
    fun reset() {
        ScriptDisplay.loader = null
        ScriptDisplay.converter = null
    }

    private fun texts(view: View): List<String> = when (view) {
        is TextView -> listOf(view.text.toString())
        is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    @Test
    fun aPageOpenedFirstAfterAColdStartIsStillTraditional() {
        ScriptDisplay.converter = null
        ScriptDisplay.loader = { { text: String -> "T:$text" } }
        settingsPreferences().edit().putBoolean("appearance.settings_traditional", true).commit()

        val home = Robolectric.buildActivity(HomeActivity::class.java).setup().get()
        var waited = 0
        while (ScriptDisplay.converter == null && waited++ < 500) Thread.sleep(10)
        Thread.sleep(50)
        shadowOf(Looper.getMainLooper()).idle()

        val shown = texts(home.findViewById(android.R.id.content)).filter { text -> text.any { it.code >= 128 } }
        assertTrue(shown.toString(), shown.isNotEmpty() && shown.all { it.startsWith("T:") })
    }
}

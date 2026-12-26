package app.msime.android.settings.ui

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import app.msime.android.theme.ThemeManager

abstract class RestylingActivity : AppCompatActivity() {
    private var style = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.applyToActivity(this)
        super.onCreate(savedInstanceState)
        style = currentStyle()
    }

    override fun onRestart() {
        super.onRestart()
        if (currentStyle() != style) recreate()
    }

    private fun currentStyle(): String = "${ThemeManager.activityStyle(this)} ${TraditionalDisplay(this).enabled}"
}

package app.msime.android.settings.ui

import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import app.msime.android.theme.Design
import app.msime.android.theme.ThemeManager

abstract class RestylingActivity : AppCompatActivity() {
    private var style = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.applyToActivity(this)
        super.onCreate(savedInstanceState)
        style = currentStyle()
    }

    override fun onContentChanged() {
        super.onContentChanged()
        val colors = Design.colors(this)
        window.setBackgroundDrawable(ColorDrawable(colors.bg))
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        val content = findViewById<ViewGroup>(android.R.id.content) ?: return
        for (index in 0 until content.childCount) {
            val root = content.getChildAt(index)
            root.setBackgroundColor(colors.bg)
            toolbars(root).forEach {
                it.setBackgroundColor(colors.bg)
                it.elevation = 0f
            }
        }
    }

    private fun toolbars(view: View): Sequence<Toolbar> = sequence {
        if (view is Toolbar) yield(view)
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) yieldAll(toolbars(view.getChildAt(index)))
        }
    }

    override fun onRestart() {
        super.onRestart()
        if (currentStyle() != style) recreate()
    }

    private fun currentStyle(): String = ThemeManager.activityStyle(this).toString()
}

package app.msime.android.settings.ui

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import app.msime.android.settings.ScriptDisplay
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore

class TraditionalDisplay(context: Context) {
    val enabled = SettingsStore(context).raw().all[SettingKeys.AppearanceSettingsTraditional.STORAGE] == true

    fun text(source: String): String {
        val converter = ScriptDisplay.converter
        if (!enabled || converter == null || source.all { it.code < 128 }) return source
        return runCatching { converter(source) }.getOrDefault(source)
    }

    fun apply(view: View) {
        if (!enabled) return
        if (ScriptDisplay.converter == null) ScriptDisplay.prepare { convert(view) }
        convert(view)
    }

    private fun convert(view: View) {
        if (view is TextView && view !is EditText) {
            val source = view.text.toString()
            val shown = text(source)
            if (shown != source) view.text = shown
        }
        if (view is ViewGroup) for (index in 0 until view.childCount) convert(view.getChildAt(index))
    }
}

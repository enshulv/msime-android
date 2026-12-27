package app.msime.android.settings.ui

import android.content.Context
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import app.msime.android.settings.ScriptDisplay
import app.msime.android.settings.pageText
import app.msime.android.settings.showsTraditional
import com.google.android.material.textfield.TextInputLayout

class TraditionalDisplay(context: Context) {
    val enabled = context.showsTraditional()

    fun text(source: String): String = pageText(source, enabled)

    fun apply(view: View) {
        if (!enabled) return
        if (ScriptDisplay.converter == null) ScriptDisplay.prepare { convert(view) }
        convert(view)
    }

    internal fun convert(view: View) {
        if (view is TextView) {
            if (view !is EditText) shownInstead(view.text)?.let { view.text = it }
            view.hint?.let(::shownInstead)?.let { view.hint = it }
        }
        if (view is TextInputLayout) view.hint?.let(::shownInstead)?.let { view.hint = it }
        if (view is ViewGroup) for (index in 0 until view.childCount) convert(view.getChildAt(index))
    }

    private fun shownInstead(current: CharSequence): CharSequence? {
        val source = current.toString()
        val shown = text(source)
        if (shown == source) return null
        if (current !is Spanned || current.length != shown.length) return shown
        return SpannableString(shown).also { TextUtils.copySpansFrom(current, 0, current.length, null, it, 0) }
    }
}

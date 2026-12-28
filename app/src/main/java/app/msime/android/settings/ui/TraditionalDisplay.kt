package app.msime.android.settings.ui

import android.content.Context
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import app.msime.android.R
import app.msime.android.settings.ScriptDisplay
import app.msime.android.settings.pageText
import app.msime.android.settings.showsTraditional
import com.google.android.material.textfield.TextInputLayout

private class AlreadyShown

class TraditionalDisplay(context: Context) {
    val enabled = context.showsTraditional()

    fun text(source: String): CharSequence {
        val shown = pageText(source, enabled)
        return if (shown == source) source else marked(SpannableString(shown))
    }

    fun apply(view: View) {
        if (!enabled) return
        if (ScriptDisplay.converter == null) ScriptDisplay.prepare { convert(view) }
        convert(view)
    }

    internal fun convert(view: View) {
        if (ScriptDisplay.converter == null) return
        if (view is TextView) {
            if (view !is EditText) showOnce(view, R.id.traditional_text, view::getText) { view.text = it }
            showOnce(view, R.id.traditional_hint, view::getHint) { view.hint = it }
        }
        if (view is TextInputLayout) showOnce(view, R.id.traditional_hint, view::getHint) { view.hint = it }
        if (view is ViewGroup) for (index in 0 until view.childCount) convert(view.getChildAt(index))
    }

    private fun showOnce(view: View, seen: Int, current: () -> CharSequence?, show: (CharSequence) -> Unit) {
        val before = current() ?: return
        if (view.getTag(seen) === before) return
        if (!isShown(before)) shownInstead(before)?.let(show)
        view.setTag(seen, current())
    }

    private fun isShown(text: CharSequence) =
        text is Spanned && text.getSpans(0, text.length, AlreadyShown::class.java).isNotEmpty()

    private fun marked(text: SpannableString) =
        text.apply { setSpan(AlreadyShown(), 0, length, Spanned.SPAN_INCLUSIVE_INCLUSIVE) }

    private fun shownInstead(current: CharSequence): CharSequence? {
        val source = current.toString()
        val shown = pageText(source, enabled)
        if (shown == source) return null
        val replacement = SpannableString(shown)
        if (current is Spanned && current.length == shown.length) {
            TextUtils.copySpansFrom(current, 0, current.length, null, replacement, 0)
        }
        return marked(replacement)
    }
}

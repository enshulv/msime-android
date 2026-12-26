package app.msime.android.home

import android.app.Activity
import android.content.DialogInterface
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper

fun View.texts(): List<String> = buildList {
    if (visibility != View.VISIBLE) return@buildList
    if (this@texts is TextView) add(text.toString())
    if (this@texts is ViewGroup) for (index in 0 until childCount) addAll(getChildAt(index).texts())
}

fun Activity.screen(): List<String> = window.decorView.texts()

private fun View.find(text: String): View? {
    if (visibility != View.VISIBLE) return null
    if (this is TextView && this.text.toString() == text) return this
    if (this !is ViewGroup) return null
    return (0 until childCount).firstNotNullOfOrNull { getChildAt(it).find(text) }
}

fun Activity.tap(text: String) {
    var view = requireNotNull(window.decorView.find(text)) { "no $text on screen: ${screen()}" }
    while (!view.hasOnClickListeners()) view = view.parent as View
    view.performClick()
    ShadowLooper.idleMainLooper()
}

fun dialog(): AlertDialog? = (ShadowDialog.getLatestDialog() as AlertDialog?)?.takeIf { it.isShowing }

fun confirm() {
    requireNotNull(dialog()).getButton(DialogInterface.BUTTON_POSITIVE).performClick()
    ShadowLooper.idleMainLooper()
}

fun decline() {
    requireNotNull(dialog()).getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
    ShadowLooper.idleMainLooper()
}

fun dialogText(): String = requireNotNull(dialog()).window!!.decorView.texts().joinToString("\n")

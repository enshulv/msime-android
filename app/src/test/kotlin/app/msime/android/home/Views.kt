package app.msime.android.home

import android.app.Activity
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodInfo
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import app.msime.android.theme.Design
import app.msime.android.theme.Ui
import com.google.android.material.card.MaterialCardView
import com.google.common.collect.ImmutableList
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper

fun openFromLauncher(): Activity {
    val application = RuntimeEnvironment.getApplication()
    val launcher = Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .setPackage(application.packageName)
    val entry = application.packageManager.queryIntentActivities(launcher, 0).single().activityInfo
    val name = entry.targetActivity ?: entry.name
    val screen = Class.forName(name).asSubclass(Activity::class.java)
    val opened = Robolectric.buildActivity(screen).setup().get()
    ShadowLooper.idleMainLooper()
    return opened
}

fun View.texts(): List<String> = buildList {
    if (visibility != View.VISIBLE) return@buildList
    if (this@texts is TextView) add(text.toString())
    if (this@texts is ViewGroup) for (index in 0 until childCount) addAll(getChildAt(index).texts())
}

fun Activity.cardAround(words: String): View {
    var view = requireNotNull(window.decorView.find(words)) { "no $words on screen: ${screen()}" }
    while (view !is MaterialCardView) view = view.parent as View
    return view
}

val View.topOnPage: Int
    get() = generateSequence(this) { it.parent as? View }.takeWhile { it.id != android.R.id.content }.sumOf { it.top }

val View.bottomOnPage: Int get() = topOnPage + height

fun Activity.groupGap(): Int = Ui.dp(this, Design.SECTION_TOP_DP)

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

fun enableThisKeyboard() {
    val application = RuntimeEnvironment.getApplication()
    val manager = application.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
    val ours = InputMethodInfo(application.packageName, "MSIMEInputService", "msime", null)
    shadowOf(manager).setEnabledInputMethodInfoList(ImmutableList.of(ours))
}

fun selectThisKeyboard() {
    enableThisKeyboard()
    val application = RuntimeEnvironment.getApplication()
    Settings.Secure.putString(
        application.contentResolver,
        Settings.Secure.DEFAULT_INPUT_METHOD,
        "${application.packageName}/.MSIMEInputService"
    )
}

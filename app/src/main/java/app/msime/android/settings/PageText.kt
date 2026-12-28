package app.msime.android.settings

import android.content.Context
import android.widget.Toast
import androidx.annotation.StringRes

fun Context.showsTraditional(): Boolean =
    SettingsStore(this).raw().all[SettingKeys.AppearanceSettingsTraditional.STORAGE] == true

fun pageText(source: String, traditional: Boolean): String =
    if (!traditional || source.all { it.code < 128 }) source else ScriptDisplay.shown(source)

fun Context.pageToast(text: CharSequence, duration: Int = Toast.LENGTH_SHORT) =
    Toast.makeText(this, pageText(text.toString(), showsTraditional()), duration).show()

fun Context.pageToast(@StringRes text: Int, duration: Int = Toast.LENGTH_SHORT) = pageToast(getString(text), duration)

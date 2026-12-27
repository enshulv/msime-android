package app.msime.android.settings.ui

import android.content.SharedPreferences
import app.msime.android.settings.DefaultingPreferences
import app.msime.android.settings.SettingControl
import app.msime.android.settings.SettingEntry
import app.msime.android.settings.SettingKeys

object StoredSettings {
    private const val SEPARATOR = ","

    private val followed: Map<String, String> = mapOf(
        SettingKeys.AssociationSentenceNeuralKeyboard.STORAGE to SettingKeys.AssociationSentenceWordlattice.STORAGE
    )

    fun read(stored: SharedPreferences, entry: SettingEntry): Any {
        val preferences = DefaultingPreferences(stored)
        val key = entry.storage
        return when (val control = entry.control) {
            is SettingControl.Switch -> preferences.getBoolean(key, followedSwitch(preferences, key, control.default))

            is SettingControl.Choice -> choice(control, preferences.all[key])

            is SettingControl.Range -> number(control, preferences.all[key])

            is SettingControl.Flags ->
                preferences.getInt(key, control.default).and((1 shl control.labels.size) - 1)

            is SettingControl.Text -> preferences.getString(key, null) ?: control.default

            is SettingControl.Selection ->
                list(preferences.getString(key, null))?.filter { it in control.values } ?: control.default

            is SettingControl.TextList -> list(preferences.getString(key, null)) ?: control.default

            is SettingControl.Table -> preferences.getString(key, null).orEmpty()

            SettingControl.Secret -> ""
        }
    }

    fun write(preferences: SharedPreferences, entry: SettingEntry, value: Any) {
        val editor = preferences.edit()
        val key = entry.storage
        when (value) {
            is Boolean -> editor.putBoolean(key, value)

            is Int -> editor.putInt(key, value)

            is Long -> if ((entry.control as? SettingControl.Range)?.long == false) {
                editor.putInt(key, value.toInt())
            } else {
                editor.putLong(key, value)
            }

            is String -> editor.putString(key, value)

            is List<*> -> editor.putString(key, value.joinToString(SEPARATOR))

            else -> throw IllegalArgumentException("no storage for ${entry.key}")
        }
        editor.apply()
    }

    private fun followedSwitch(preferences: SharedPreferences, key: String, default: Boolean): Boolean =
        followed[key]?.let { preferences.getBoolean(it, default) } ?: default

    private fun choice(control: SettingControl.Choice, stored: Any?): Any {
        val prefixed = stored is String && control.prefixes.any { stored.length > it.length && stored.startsWith(it) }
        val known = stored in control.values || prefixed
        return if (stored != null && known) stored else control.default
    }

    private fun number(control: SettingControl.Range, stored: Any?): Long {
        val value = when {
            stored is Int && !control.long -> stored.toLong()
            stored is Long && control.long -> stored
            else -> return control.default
        }
        return if (value in control.extra) value else value.coerceIn(control.min, control.max)
    }

    private fun list(stored: String?): List<String>? = stored?.split(SEPARATOR)?.filter { it.isNotEmpty() }
}

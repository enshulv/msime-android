package app.msime.android.settings

import android.content.Context
import android.content.SharedPreferences

private const val SWIPE_HINT_DONE = "home.swipe_hint_done"

class HomeHints(context: Context) {
    private val store = SettingsStore(context)

    fun showsSwipeHint(): Boolean = !store.getBool(SWIPE_HINT_DONE, false) &&
        store.read(SettingKeys.AndroidSwipeSymbolDirection) == SettingsStore.SWIPE_SYMBOL_DOWN

    fun swipeHintDone() {
        if (!store.getBool(SWIPE_HINT_DONE, false)) store.setBool(SWIPE_HINT_DONE, true)
    }

    fun observeSwipeHint(changed: () -> Unit): AutoCloseable {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == SWIPE_HINT_DONE) changed()
        }
        store.raw().registerOnSharedPreferenceChangeListener(listener)
        return AutoCloseable { store.raw().unregisterOnSharedPreferenceChangeListener(listener) }
    }
}

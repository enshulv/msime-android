package app.msime.android.settings

import android.content.Context
import android.content.SharedPreferences

private const val FIRST_TRY_DONE = "home.first_try_done"
private const val SWIPE_HINT_DONE = "home.swipe_hint_done"
private const val RECOVER_HINTS_SHOWN = "home.recover_hints_shown"
private const val RECOVER_HINTS = 2

class HomeHints(context: Context) {
    private val store = SettingsStore(context)

    fun takeFirstTry(): Boolean {
        if (store.getBool(FIRST_TRY_DONE, false)) return false
        store.setBool(FIRST_TRY_DONE, true)
        return true
    }

    fun showsSwipeHint(): Boolean = !store.getBool(SWIPE_HINT_DONE, false) &&
        store.read(SettingKeys.AndroidSwipeSymbolDirection) == SettingsStore.SWIPE_SYMBOL_DOWN

    fun takeRecoverHint(): Boolean {
        val shown = store.getInt(RECOVER_HINTS_SHOWN, 0)
        if (shown >= RECOVER_HINTS) return false
        store.setInt(RECOVER_HINTS_SHOWN, shown + 1)
        return true
    }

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

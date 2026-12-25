package app.msime.android.settings

import android.content.Context

class NetworkConsent(context: Context) {
    private val accepted = context.applicationContext.getSharedPreferences("msime_consent", Context.MODE_PRIVATE)

    fun needsNotice(feature: String, destination: String): Boolean = accepted.getString(feature, null) != destination

    fun accept(feature: String, destination: String) {
        accepted.edit().putString(feature, destination).apply()
    }
}

package app.msime.android.settings

import android.content.Context

class NetworkConsent(context: Context) {
    private val records = context.applicationContext.getSharedPreferences("msime_consent", Context.MODE_PRIVATE)

    fun accepted(feature: String, destination: String): Boolean =
        destination in records.getString(feature, null).orEmpty().split(SEPARATOR)

    fun accept(feature: String, destinations: Collection<String>) {
        records.edit().putString(feature, destinations.joinToString(SEPARATOR)).apply()
    }

    fun forget(feature: String) {
        records.edit().remove(feature).apply()
    }

    private companion object {
        const val SEPARATOR = "\n"
    }
}

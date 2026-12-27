package app.msime.android.upgrade

import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.settings.MAX_OWN_FILE_JSON_ELEMENTS
import app.msime.android.settings.boundedJson
import org.json.JSONArray

private const val APP_PREFIX = "app:"

internal fun recentItems(stored: String): List<String> {
    val items = JSONArray(boundedJson(stored, MAX_OWN_FILE_JSON_ELEMENTS))
    return (0 until items.length()).map { items.getString(it) }
}

internal fun appModes(stored: Map<String, *>): Map<String, Boolean> = buildMap {
    for ((key, english) in stored) {
        if (key.startsWith(APP_PREFIX) && english is Boolean) put(key.removePrefix(APP_PREFIX), english)
    }
}

internal fun clipboardEntries(file: String): List<ClipboardHistory.Entry> {
    val items = JSONArray(boundedJson(file, MAX_OWN_FILE_JSON_ELEMENTS))
    return (0 until items.length()).map { index ->
        val item = items.optJSONObject(index)
        if (item == null) {
            ClipboardHistory.Entry(items.getString(index), (items.length() - index).toLong(), false)
        } else {
            ClipboardHistory.Entry(item.getString("text"), item.optLong("timestampMs"), item.optBoolean("pinned"))
        }
    }
}

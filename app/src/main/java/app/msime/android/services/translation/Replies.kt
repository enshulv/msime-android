package app.msime.android.services.translation

import app.msime.android.settings.boundedJson
import org.json.JSONException
import org.json.JSONObject

internal fun <T> parsed(read: () -> T?): T? = try {
    read()
} catch (e: JSONException) {
    null
}

internal fun chatMessage(role: String, content: String): JSONObject =
    JSONObject().put("role", role).put("content", content)

internal fun chatContent(body: String): String =
    JSONObject(boundedJson(body)).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")

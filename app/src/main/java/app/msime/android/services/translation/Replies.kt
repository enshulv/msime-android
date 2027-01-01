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

private val WHITESPACE = Regex("[\\s\\u00A0\\u3000]+")

internal fun tidied(translation: String?): String? {
    if (translation == null || !wellFormed(translation)) return null
    return translation.replace(WHITESPACE, " ").trim().ifEmpty { null }
}

private fun wellFormed(text: String): Boolean = text.codePoints().noneMatch { it == 0xFFFD || it in 0xD800..0xDFFF }

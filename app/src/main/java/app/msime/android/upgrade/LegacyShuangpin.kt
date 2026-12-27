package app.msime.android.upgrade

import app.msime.android.data.custom.builtinShuangpinLayout
import app.msime.android.data.custom.shuangpinLayouts
import app.msime.android.data.custom.shuangpinReadings
import java.io.File
import org.json.JSONObject

private const val CARRIED_LAYOUT = "upgraded"
private val PARTS = listOf("initials", "finals", "zero_initials")

internal const val CARRIED_LAYOUT_ID = "custom/$CARRIED_LAYOUT"

internal fun customLayoutText(preferences: JSONObject, displayName: String = CARRIED_LAYOUT): String? {
    val custom = preferences.group("shuangpin_custom_profile")
    if (PARTS.all { custom.group(it).length() == 0 }) return null
    val text = StringBuilder("name = \"$displayName\"\nzero_initial_rule = \"full_pinyin\"\n")
    for (part in PARTS) {
        val table = custom.group(part)
        text.append("\n[$part]\n")
        for (key in table.keys()) text.append(key).append(" = ").append(quoted(table.text(key, ""))).append('\n')
    }
    return text.toString()
}

internal fun writeCustomLayout(files: File, text: String) {
    val target = File(files, "shuangpin/custom/$CARRIED_LAYOUT.toml")
    if (target.exists()) return
    writeWholeDurably(target, text.toByteArray(), ".tmp")
}

internal fun customLayoutNeedsEditing(files: File): Boolean =
    shuangpinLayouts(files).list().any { it.name == CARRIED_LAYOUT && it.errors.isNotEmpty() }

internal fun usesShuangpin(preferences: JSONObject): Boolean =
    "shuangpin" in listOf(preferences.text("scheme", "quanpin"), preferences.text("last_chinese_scheme", ""))

internal fun oldShuangpinReadings(preferences: JSONObject): ((List<String>) -> List<String>)? {
    if (!usesShuangpin(preferences)) return null
    val profile = preferences.text("shuangpin_profile", "xiaohe")
    val layout = if (profile == "custom") {
        customLayoutText(preferences) ?: return null
    } else {
        builtinShuangpinLayout(SHUANGPIN.indexOf(profile).coerceAtLeast(0))
    }
    return { contexts -> shuangpinReadings(layout, contexts) }
}

internal fun wubiDictionary(preferences: JSONObject): String = when (preferences.optString("wubi_profile")) {
    "wubi98" -> "wubi98"
    "wubixsj" -> "wubixsj"
    else -> "wubi"
}

private fun quoted(value: String): String {
    val plain = value.filter { it >= ' ' }
    return if ('"' in plain) "'" + plain.replace("'", "") + "'" else "\"$plain\""
}

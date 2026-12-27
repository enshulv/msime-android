package app.msime.android.packs

import app.msime.android.settings.boundedJson
import java.io.File
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

private const val FORMAT = 1

internal class PackState(
    val enabled: MutableMap<PackKind, List<String>>,
    val order: MutableList<String>,
    val decided: MutableSet<String>
)

internal class PackStates(private val file: File) {
    fun read(): PackState {
        if (!file.isFile) return empty()
        return try {
            parse(JSONObject(boundedJson(file.readText())))
        } catch (error: JSONException) {
            file.renameTo(File(file.path + ".damaged"))
            empty()
        }
    }

    fun update(change: (PackState) -> Unit) {
        val state = read()
        change(state)
        val enabled = JSONObject()
        for ((kind, ids) in state.enabled) enabled.put(kind.id, jsonOf(ids))
        val written = JSONObject()
            .put("format", FORMAT)
            .put("enabled", enabled)
            .put("order", jsonOf(state.order))
            .put("decided", jsonOf(state.decided))
        writeDurably(file, written.toString().toByteArray())
    }

    private fun jsonOf(items: Collection<String>) = JSONArray(items)

    private fun empty() = PackState(mutableMapOf(), mutableListOf(), mutableSetOf())

    private fun parse(written: JSONObject): PackState {
        val state = empty()
        val enabled = written.getJSONObject("enabled")
        for (name in enabled.keys()) {
            val kind = PackKind.of(name) ?: continue
            state.enabled[kind] = strings(enabled.getJSONArray(name))
        }
        state.order.addAll(strings(written.getJSONArray("order")))
        state.decided.addAll(strings(written.getJSONArray("decided")))
        return state
    }

    private fun strings(array: JSONArray): List<String> = (0 until array.length()).map(array::getString)
}

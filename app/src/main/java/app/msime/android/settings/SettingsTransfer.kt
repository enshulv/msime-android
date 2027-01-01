/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

class AppliedSettings(
    val keptOff: List<String>,
    val proxyIgnored: Boolean = false,
    val turnedOff: List<String> = emptyList()
)

class SettingsTransfer(
    private val store: SettingsStore,
    private val consent: SettingsRewrite,
    catalog: List<SettingEntry> = SettingCatalog.entries
) {
    private val portable = catalog.filter { it.storage.isNotEmpty() && it.control != SettingControl.Secret }
    private val travelling = portable.filterNot { it.key.startsWith(PROXY) }

    fun export(): String {
        val result = JSONObject()
        val stored = store.raw().all
        for (entry in travelling) result.put(entry.key, encode(entry.control, stored[entry.storage]))
        return result.toString()
    }

    fun restore(text: String): AppliedSettings? = apply(text) { entry, file, _ ->
        if (file.has(entry.key)) Change.Store(decode(entry.control, file.get(entry.key))) else Change.Remove
    }

    fun adopt(text: String): AppliedSettings? = apply(text) { entry, file, current ->
        val superseded = entry.storage == SettingKeys.AndroidHelpcodeScheme.STORAGE
        if (!file.has(entry.key) || superseded || entry.key.startsWith(SYNC)) return@apply Change.Keep
        val incoming = decode(entry.control, file.get(entry.key))
        val unsaid = incoming == default(entry.control) && !entry.sendsNothingAt(incoming)
        if (unsaid || incoming == current) Change.Keep else Change.Store(incoming)
    }

    fun reset() {
        val edit = store.raw().edit()
        for (entry in portable) edit.remove(entry.storage)
        edit.apply()
    }

    private sealed interface Change {
        object Keep : Change

        object Remove : Change

        class Store(val value: Any) : Change
    }

    private fun apply(text: String, decide: (SettingEntry, JSONObject, Any) -> Change): AppliedSettings? {
        val file = parse(text)?.also(::separateShuangpinSpelling) ?: return null
        val stored = store.raw().all
        val edit = store.raw().edit()
        val keptOff = mutableListOf<String>()
        val turnedOff = mutableListOf<String>()
        for (entry in travelling) {
            val current = stored[entry.storage]?.let { read(entry.control, it) } ?: default(entry.control)
            val change = decide(entry, file, current)
            val switchesOn = change is Change.Store && entry.turnsOnSending(current, change.value)
            if (change is Change.Store && entry.turnsOnSending(change.value, current)) turnedOff.add(entry.title)
            when {
                switchesOn -> keptOff.add(entry.title)
                change is Change.Remove -> edit.remove(entry.storage)
                change is Change.Store -> write(edit, entry.storage, change.value)
            }
        }
        consent.rewrite(edit::apply)
        return AppliedSettings(keptOff, carriesAnotherProxy(file, stored), turnedOff)
    }

    private fun separateShuangpinSpelling(file: JSONObject) {
        val field = SettingKeys.AppearanceTsfPreeditShuangpinQuanpin
        if (file.opt(field.MIGRATED_FROM) != "quanpin" || file.has(field.KEY)) return
        file.put(field.KEY, file.opt(SettingKeys.AppearanceTsfPreeditStyle.KEY) != "raw")
        file.put(SettingKeys.AppearanceCandidateWindowPreeditShuangpinQuanpin.KEY, true)
    }

    private fun carriesAnotherProxy(file: JSONObject, stored: Map<String, *>): Boolean =
        portable.filter { it.key.startsWith(PROXY) && file.has(it.key) }.any { entry ->
            val incoming = decode(entry.control, file.get(entry.key))
            val current = stored[entry.storage]?.let { read(entry.control, it) } ?: default(entry.control)
            incoming != default(entry.control) && incoming != current
        }

    private fun write(edit: android.content.SharedPreferences.Editor, key: String, value: Any) {
        when (value) {
            is Boolean -> edit.putBoolean(key, value)
            is Int -> edit.putInt(key, value)
            is Long -> edit.putLong(key, value)
            is String -> edit.putString(key, value)
            is List<*> -> edit.putString(key, value.joinToString(SEPARATOR))
            is Map<*, *> -> edit.putString(key, JSONObject(value).toString())
        }
    }

    private fun default(control: SettingControl): Any = when (control) {
        is SettingControl.Switch -> control.default
        is SettingControl.Choice -> control.default
        is SettingControl.Range -> if (control.long) control.default else control.default.toInt()
        is SettingControl.Flags -> control.default
        is SettingControl.Text -> control.default
        is SettingControl.Selection -> control.default
        is SettingControl.TextList -> control.default
        is SettingControl.Table -> control.default
        SettingControl.Secret -> ""
    }

    private fun read(control: SettingControl, stored: Any): Any? = when (control) {
        is SettingControl.Switch -> stored as? Boolean

        is SettingControl.Choice -> stored.takeIf { accepts(control, it) }

        is SettingControl.Range -> (stored as? Number)?.let { if (control.long) it.toLong() else it.toInt() }

        is SettingControl.Flags -> stored as? Int

        is SettingControl.Text -> stored as? String

        is SettingControl.Selection, is SettingControl.TextList ->
            (stored as? String)?.split(SEPARATOR)?.filter { it.isNotEmpty() }

        is SettingControl.Table -> (stored as? String)?.let(::parse)?.let(::strings)

        SettingControl.Secret -> null
    }

    private fun accepts(control: SettingControl.Choice, value: Any): Boolean =
        value in control.values || (value is String && control.prefixes.any { value.startsWith(it) })

    private fun encode(control: SettingControl, stored: Any?): Any {
        val value = stored?.let { read(control, it) } ?: default(control)
        return when (control) {
            is SettingControl.Choice -> {
                val index = control.values.indexOf(value)
                if (index >= 0) control.names[index] else value
            }

            else -> when (value) {
                is List<*> -> JSONArray(value)
                is Map<*, *> -> JSONObject(value)
                else -> value
            }
        }
    }

    private fun decode(control: SettingControl, json: Any): Any = when (control) {
        is SettingControl.Switch -> json as? Boolean ?: control.default

        is SettingControl.Choice -> choose(control, json.toString().takeIf { json is String || json is Number })

        is SettingControl.Range -> clamp(control, integer(json))

        is SettingControl.Flags ->
            integer(json)?.coerceIn(0L, (1L shl control.labels.size) - 1)?.toInt() ?: control.default

        is SettingControl.Text -> json as? String ?: control.default

        is SettingControl.Selection -> texts(json)
            ?.filter { it in control.values }?.distinct()?.take(control.max) ?: control.default

        is SettingControl.TextList -> texts(json) ?: control.default

        is SettingControl.Table -> (json as? JSONObject)?.let(::strings) ?: control.default

        SettingControl.Secret -> ""
    }

    private fun choose(control: SettingControl.Choice, name: String?): Any {
        if (name == null) return control.default
        val index = control.names.indexOf(name)
        return when {
            index >= 0 -> control.values[index]
            control.prefixes.any { name.startsWith(it) && name.length > it.length } -> name
            else -> control.default
        }
    }

    private fun clamp(control: SettingControl.Range, value: Long?): Any {
        val bounded = when {
            value == null -> control.default
            value in control.extra -> value
            else -> value.coerceIn(control.min, control.max)
        }
        return if (control.long) bounded else bounded.toInt()
    }

    private fun integer(json: Any): Long? = when (json) {
        is Int -> json.toLong()
        is Long -> json
        else -> null
    }

    private fun texts(json: Any): List<String>? {
        val array = json as? JSONArray ?: return null
        val items = (0 until array.length()).map { array.opt(it) as? String ?: return null }
        return items.filter { it.isNotEmpty() && SEPARATOR !in it }
    }

    private fun strings(json: JSONObject): Map<String, String>? {
        val result = linkedMapOf<String, String>()
        for (key in json.keys()) result[key] = json.opt(key) as? String ?: return null
        return result
    }

    companion object {
        private const val SEPARATOR = ","
        private const val SYNC = "sync."
        private const val PROXY = "network."

        fun isValid(text: String): Boolean = parse(text) != null

        private fun parse(text: String): JSONObject? = try {
            JSONObject(boundedJson(text))
        } catch (e: JSONException) {
            null
        }
    }
}

fun SettingEntry.sendsNothingAt(value: Any): Boolean = offline.isNotEmpty() && value.toString() == offline

fun SettingEntry.turnsOnSending(current: Any, incoming: Any): Boolean =
    sendsNothingAt(current) && !sendsNothingAt(incoming)

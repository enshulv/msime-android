package app.msime.android.ime

import android.content.SharedPreferences
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.activeMode
import app.msime.android.engine.pickedText
import app.msime.android.engine.preeditFull
import app.msime.android.engine.preeditSplit
import app.msime.android.engine.shuangpinCodes
import app.msime.android.engine.typedCapitals
import app.msime.android.engine.zhuyinActive
import app.msime.android.settings.BooleanSetting
import app.msime.android.settings.CustomSchemeChoice
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.read
import java.io.File

data class Preedit(
    val inline: String,
    val bar: String,
    val keys: String = "",
    val barKeys: String = "",
    val picked: String = "",
    val swapped: List<Int> = emptyList()
) {
    fun after(words: String): Preedit = if (words.isEmpty()) {
        this
    } else {
        Preedit(
            "$words $inline",
            "$words $bar",
            "$words $inline",
            "$words $bar",
            words,
            swapped.map { it + words.length + 1 }
        )
    }
}

private const val MOST_DROPPED_KEYS = 2

fun swappedLetters(raw: String, reading: String, shown: String): List<Int> {
    fun Char.isKey() = this in 'a'..'z' || this in 'A'..'Z'
    val read = reading.filter { it.isKey() }
    if (shown.filter { it.isKey() } != read) return emptyList()
    val typed = raw.filter { it.isKey() }.takeLast(read.length + MOST_DROPPED_KEYS)
    if (typed.length < read.length) return emptyList()
    val changed = changedLetters(typed, read)
    return shown.indices.filter { shown[it].isKey() }.filterIndexed { at, _ -> at in changed }
}

private fun changedLetters(typed: String, read: String): Set<Int> {
    fun differ(at: Int, key: Int) = if (read[at - 1].equals(typed[key - 1], ignoreCase = true)) 0 else 1
    val cost = Array(read.length + 1) { IntArray(typed.length + 1) }
    for (at in 1..read.length) {
        cost[at][0] = read.length + typed.length
        for (key in 1..typed.length) {
            cost[at][key] = minOf(cost[at - 1][key - 1] + differ(at, key), cost[at][key - 1] + 1)
        }
    }
    val changed = mutableSetOf<Int>()
    var at = read.length
    var key = typed.length
    while (at > 0 && key > 0) {
        if (cost[at][key] == cost[at - 1][key - 1] + differ(at, key)) {
            if (differ(at, key) == 1) changed.add(at - 1)
            at--
        }
        key--
    }
    return changed
}

fun choosePreedit(typed: String, full: () -> String, inlineFull: Boolean, barFull: Boolean): Preedit {
    val spelled = if (inlineFull || barFull) full() else typed
    return Preedit(if (inlineFull) spelled else typed, if (barFull) spelled else typed)
}

private val SYLLABLE_GAP = Regex("(?<=[a-z']) (?=[a-z])")

fun separatedSyllables(reading: String): String = reading.replace(SYLLABLE_GAP, "'")

fun shownPreedit(engine: MsimeEngine, settings: SettingsStore): Preedit {
    val inlineFull = settings.read(SettingKeys.AppearanceTsfPreeditShuangpinQuanpin)
    val barFull = settings.read(SettingKeys.AppearanceCandidateWindowPreeditShuangpinQuanpin)
    val shown = choosePreedit(engine.preeditSplit(), { engine.preeditFull() }, inlineFull, barFull)
    val ownDisplay = engine.activeMode() != null || engine.zhuyinActive()
    val typed = typedKeys(settings, ownDisplay, engine.raw(), engine.preedit())
    val spellsCodes = !ownDisplay && engine.scheme.shuangpinCodes
    fun keysFor(full: Boolean) = if (full &&
        spellsCodes
    ) {
        engine.preeditFull().filterNot { it == ' ' || it == SEPARATOR }
    } else {
        typed
    }
    val capitals = !ownDisplay && engine.typedCapitals()
    fun asShown(text: String) = when {
        ownDisplay -> text
        capitals -> text.replace(" ", "")
        else -> separatedSyllables(text)
    }
    fun asTyped(text: String) = if (capitals) text.replace(" ", "") else text
    val line = asShown(shown.bar)
    val swapped = if (ownDisplay || settings.keyboardType() in GRID_KEYBOARDS) {
        emptyList()
    } else {
        swappedLetters(engine.raw(), engine.preedit(), line)
    }
    return shown.copy(
        inline = asShown(shown.inline),
        bar = line,
        keys = asTyped(keysFor(inlineFull)),
        barKeys = asTyped(keysFor(barFull)),
        swapped = swapped
    ).after(engine.pickedText())
}

class SchemeSettings(val quanpinTable: String, val shuangpinTable: String, val layoutId: String, val layout: String?) {
    val tableVersions: List<Triple<String, Long, Long>> =
        listOf(quanpinTable, shuangpinTable).map { Triple(it, File(it).lastModified(), File(it).length()) }

    companion object {
        private const val CUSTOM = "custom/"
        private const val FALLBACK_TABLE = "ziranma"
        private const val MAX_LAYOUT_BYTES = 64 * 1024

        fun read(prefs: SharedPreferences, filesDir: File): SchemeSettings {
            fun on(setting: BooleanSetting) = prefs.read(setting)
            val quanpin = on(SettingKeys.HelpcodeQuanpinHelpcode)
            val shuangpin = on(SettingKeys.HelpcodeShuangpinHelpcode) ||
                on(SettingKeys.HelpcodeShuangpinMidSentenceHelpcode) ||
                on(SettingKeys.HelpcodeShuangpinDirectHelpcode)
            val quanpinSchema = SettingKeys.HelpcodeQuanpinHelpcodeSchema
            val shuangpinSchema = SettingKeys.HelpcodeShuangpinHelpcodeSchema
            val layoutId = prefs.getString(SettingKeys.AndroidShuangpinCustom.STORAGE, null)
                ?: SettingKeys.AndroidShuangpinCustom.DEFAULT
            return SchemeSettings(
                if (quanpin) {
                    table(filesDir, quanpinSchema.read(prefs.getString(quanpinSchema.STORAGE, null)))
                } else {
                    ""
                },
                if (shuangpin) {
                    table(filesDir, shuangpinSchema.read(prefs.getString(shuangpinSchema.STORAGE, null)))
                } else {
                    ""
                },
                layoutId,
                layout(filesDir, layoutId)
            )
        }

        private fun customName(id: String): String? = id.removePrefix(CUSTOM).takeIf {
            id.startsWith(CUSTOM) && it.isNotEmpty() && !it.startsWith(".") && '/' !in it && '\\' !in it
        }

        private fun table(filesDir: File, schema: String): String {
            val directory = File(filesDir, "helpcode")
            val withdrawn = schema in CustomSchemeChoice.WITHDRAWN_TABLES
            val wanted = if (withdrawn) CUSTOM + schema else schema
            if (!wanted.startsWith(CUSTOM)) return File(directory, "$wanted.txt").path
            val custom = customName(wanted)?.let { File(directory, "$CUSTOM$it.txt") }?.takeIf { it.isFile }
            return custom?.path ?: if (withdrawn) "" else File(directory, "$FALLBACK_TABLE.txt").path
        }

        private fun layout(filesDir: File, id: String): String? {
            val name = customName(id) ?: return null
            val file = File(filesDir, "shuangpin/$CUSTOM$name.toml")
            if (!file.isFile || file.length() > MAX_LAYOUT_BYTES) return null
            return runCatching { file.readText() }.getOrNull()
        }
    }
}

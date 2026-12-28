package app.msime.android.ime

import android.content.SharedPreferences
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.activeMode
import app.msime.android.engine.pickedText
import app.msime.android.engine.preeditFull
import app.msime.android.engine.typedCapitals
import app.msime.android.engine.zhuyinActive
import app.msime.android.settings.BooleanSetting
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.read
import java.io.File

data class Preedit(val inline: String, val bar: String, val keys: String = "", val picked: String = "") {
    fun after(words: String): Preedit =
        if (words.isEmpty()) this else Preedit("$words $inline", "$words $bar", "$words $inline", words)
}

fun choosePreedit(typed: String, full: () -> String, mode: String, barShowsFull: Boolean): Preedit {
    val inlineFull = mode == SettingKeys.InputShuangpinPreeditMode.VALUES[1]
    val barFull = inlineFull || barShowsFull
    val spelled = if (barFull) full() else typed
    return Preedit(if (inlineFull) spelled else typed, spelled)
}

private val SYLLABLE_GAP = Regex("(?<=[a-z']) (?=[a-z])")

fun separatedSyllables(reading: String): String = reading.replace(SYLLABLE_GAP, "'")

fun shownPreedit(engine: MsimeEngine, settings: SettingsStore): Preedit {
    val mode = SettingKeys.InputShuangpinPreeditMode
    val bar = SettingKeys.AppearanceCandidateWindowPreeditShuangpinQuanpin
    val shown = choosePreedit(
        engine.preedit(),
        { engine.preeditFull() },
        settings.getString(mode.STORAGE, mode.DEFAULT) ?: mode.DEFAULT,
        settings.getBool(bar.STORAGE, bar.DEFAULT)
    )
    val ownDisplay = engine.activeMode() != null || engine.zhuyinActive()
    val keys = typedKeys(settings, ownDisplay, engine.raw(), engine.preedit())
    val capitals = !ownDisplay && engine.typedCapitals()
    fun asShown(text: String) = when {
        ownDisplay -> text
        capitals -> text.replace(" ", "")
        else -> separatedSyllables(text)
    }
    fun asTyped(text: String) = if (capitals) text.replace(" ", "") else text
    return shown.copy(inline = asShown(shown.inline), bar = asShown(shown.bar), keys = asTyped(keys))
        .after(engine.pickedText())
}

class SchemeSettings(val quanpinTable: String, val shuangpinTable: String, val layoutId: String, val layout: String?) {
    val tableVersions: List<Triple<String, Long, Long>> =
        listOf(quanpinTable, shuangpinTable).map { Triple(it, File(it).lastModified(), File(it).length()) }

    companion object {
        private const val CUSTOM = "custom/"
        private const val FALLBACK_TABLE = "lantian"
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
            if (!schema.startsWith(CUSTOM)) return File(directory, "$schema.txt").path
            val custom = customName(schema)?.let { File(directory, "$CUSTOM$it.txt") }?.takeIf { it.isFile }
            return (custom ?: File(directory, "$FALLBACK_TABLE.txt")).path
        }

        private fun layout(filesDir: File, id: String): String? {
            val name = customName(id) ?: return null
            val file = File(filesDir, "shuangpin/$CUSTOM$name.toml")
            if (!file.isFile || file.length() > MAX_LAYOUT_BYTES) return null
            return runCatching { file.readText() }.getOrNull()
        }
    }
}

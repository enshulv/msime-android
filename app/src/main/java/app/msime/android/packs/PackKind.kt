package app.msime.android.packs

import androidx.annotation.StringRes
import app.msime.android.R

enum class Enabling(val mostOn: Int?) { NEVER(null), ONE_AT_A_TIME(1), UP_TO_SIXTEEN(16), ANY_NUMBER(null) }

enum class PackReader { KEY_SOUNDS, COMMAND_MODE, PHRASE_CANDIDATES, SCHEME_HELPCODE, SYMBOL_PANEL, NOTHING_YET }

enum class PackKind(val id: String, @StringRes val label: Int, val enabling: Enabling, val reader: PackReader) {
    SOUND("sound", R.string.packs_kind_sound, Enabling.ONE_AT_A_TIME, PackReader.KEY_SOUNDS),
    COMMAND_TABLE("command_table", R.string.packs_kind_command_table, Enabling.UP_TO_SIXTEEN, PackReader.COMMAND_MODE),
    PHRASE_TABLE(
        "phrase_table",
        R.string.packs_kind_phrase_table,
        Enabling.UP_TO_SIXTEEN,
        PackReader.PHRASE_CANDIDATES
    ),
    HELPCODE("helpcode", R.string.packs_kind_helpcode, Enabling.NEVER, PackReader.SCHEME_HELPCODE),
    WORDBOOK("wordbook", R.string.packs_kind_wordbook, Enabling.NEVER, PackReader.NOTHING_YET),
    SYMBOL_SET("symbol_set", R.string.packs_kind_symbol_set, Enabling.ANY_NUMBER, PackReader.SYMBOL_PANEL),
    MUSIC("music", R.string.packs_title, Enabling.NEVER, PackReader.NOTHING_YET),
    EFFECT("effect", R.string.packs_title, Enabling.NEVER, PackReader.NOTHING_YET),
    SCRIPT("script", R.string.packs_title, Enabling.NEVER, PackReader.NOTHING_YET);

    companion object {
        fun of(id: String): PackKind? = values().firstOrNull { it.id == id }
    }
}

private val RESERVED = mapOf(
    PackKind.SOUND to setOf(
        "default",
        "twinkle",
        "msime-typewriter",
        "msime-bubble",
        "msime-8bit",
        "msime-woodblock",
        "msime-pentatonic",
        "msime-canon",
        "msime-ode-to-joy"
    ),
    PackKind.MUSIC to setOf("msime-music-lofi", "msime-music-ambient"),
    PackKind.PHRASE_TABLE to setOf("latex-symbols"),
    PackKind.SCRIPT to setOf("uuid")
)

internal fun reserved(kind: PackKind, id: String): Boolean = id in RESERVED[kind].orEmpty()

private val PACK_ID = Regex("[a-z0-9][a-z0-9._-]{0,63}")

internal fun validPackId(id: String): Boolean = PACK_ID.matches(id)

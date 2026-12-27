package app.msime.android.packs

enum class PackKind(val id: String) {
    SOUND("sound"),
    COMMAND_TABLE("command_table"),
    PHRASE_TABLE("phrase_table"),
    HELPCODE("helpcode"),
    WORDBOOK("wordbook"),
    SYMBOL_SET("symbol_set"),
    MUSIC("music"),
    EFFECT("effect"),
    SCRIPT("script");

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

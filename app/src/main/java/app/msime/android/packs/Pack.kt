package app.msime.android.packs

class Pack(
    val kind: PackKind,
    val id: String,
    val name: String,
    val version: String,
    val license: String,
    val author: String?,
    val description: String?,
    val content: PackContent
) {
    val usable: Boolean get() = content != PackContent.Unused

    val key: String get() = packKey(kind, id)
}

class Command(val trigger: String, val title: String, val template: String)

class PackPhrase(val code: String, val text: String, val position: Int?)

enum class SymbolTab(val id: String) { SYMBOLS("symbols"), KAOMOJI("kaomoji") }

class SymbolGroup(val tab: SymbolTab, val title: String, val keywords: String?, val items: List<String>)

enum class SoundEvent(val id: String) {
    DEFAULT("default"),
    SPACE("space"),
    ENTER("enter"),
    BACKSPACE("backspace"),
    COMMIT("commit"),
    ACHIEVEMENT("achievement")
}

sealed interface PackContent {
    class KeySounds(val samples: Map<SoundEvent, String>) : PackContent

    class CommandTable(val commands: List<Command>) : PackContent

    class PhraseList(val phrases: List<PackPhrase>) : PackContent

    class Helpcode(val table: String, val skipped: Int) : PackContent

    class Wordbook(val file: String) : PackContent

    class SymbolSet(val groups: List<SymbolGroup>) : PackContent

    object Unused : PackContent
}

internal fun packKey(kind: PackKind, id: String): String = "${kind.id}/$id"

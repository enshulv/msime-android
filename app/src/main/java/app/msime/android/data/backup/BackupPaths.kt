package app.msime.android.data.backup

import app.msime.android.data.WubiTables

internal object BackupPaths {
    const val MANIFEST = "manifest.json"
    const val SETTINGS = "settings.json"
    const val USER_DATA = "userdata/"
    const val SNAPSHOT = "userdata/snapshot.tsv"
    const val SEEDS = "userdata/seeds/"
    const val TRANSLATIONS = "custom_translations.txt"
    const val SHUANGPIN = "shuangpin/custom/"
    const val HELPCODE = "helpcode/custom/"
    const val WUBI = "${WubiTables.FOLDER}/"
    const val STATISTICS = "stats.json"
    const val DICTIONARY = "dictionary/"
    const val MODELS = "models/"
    const val SKINS = "skins/"
    const val PACKS = "packs/"
    private const val PACK_STATE = "${PACKS}state.json"

    private val dictionaries = listOf("quanpin", "wubi", "english", "quick").map { "$DICTIONARY$it.txt" }

    fun isSafe(path: String): Boolean = !path.startsWith("/") && '\\' !in path && ':' !in path &&
        path.removeSuffix("/").split('/').none { it == "" || it == "." || it == ".." }

    fun isListed(path: String): Boolean = when {
        path == SETTINGS || path == SNAPSHOT || path == TRANSLATIONS || path == STATISTICS -> true
        path in dictionaries -> true
        path.startsWith(WUBI) -> isWubiTable(path)
        path.startsWith(SEEDS) -> path.removePrefix(SEEDS).let { '/' !in it && it.endsWith(".tsv") }
        path.startsWith(PACKS) -> path == PACK_STATE || path.removePrefix(PACKS).split('/').size >= 3
        path.startsWith(SKINS) -> path.removePrefix(SKINS).let { '/' !in it && it.endsWith(".json") }
        else -> listOf(SHUANGPIN, HELPCODE, MODELS).any { path.startsWith(it) && path.length > it.length }
    }

    fun isWubiTable(path: String): Boolean = path.removePrefix(WUBI) in WubiTables.fileNames

    fun isModel(path: String): Boolean = path.startsWith(MODELS)

    fun isPack(path: String): Boolean = path.startsWith(PACKS)

    fun isDictionary(path: String): Boolean = path.startsWith(DICTIONARY) && path.endsWith(".txt")
}

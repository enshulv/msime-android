package app.msime.android.settings

import android.content.SharedPreferences

private const val GUIDE_CLOSED = "edition_guide_closed"

enum class ReleasedEdition {
    PINYIN,
    WUBI,
    JAPANESE,
    ZHUYIN,
    VIETNAMESE,
    TIBETAN;

    val id: String get() = name.lowercase()

    val packageName: String get() = "app.msime.android.$id"

    companion object {
        fun of(id: String): ReleasedEdition? = values().firstOrNull { it.id == id }
    }
}

fun SharedPreferences.markEditionImported(edition: ReleasedEdition) {
    edit().putBoolean(imported(edition), true).commit()
}

fun SharedPreferences.closeEditionGuide() {
    edit().putBoolean(GUIDE_CLOSED, true).commit()
}

fun SharedPreferences.editionsToGuide(installed: (String) -> Boolean): List<ReleasedEdition> =
    if (getBoolean(GUIDE_CLOSED, false)) {
        emptyList()
    } else {
        ReleasedEdition.values().filter { !getBoolean(imported(it), false) && installed(it.packageName) }
    }

private fun imported(edition: ReleasedEdition): String = "imported_edition_${edition.id}"

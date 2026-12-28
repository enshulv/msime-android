package app.msime.android.settings.ui

import app.msime.android.settings.SettingCatalog
import app.msime.android.settings.SettingEntry
import app.msime.android.settings.SettingLevel
import app.msime.android.settings.SettingPage

data class SearchItem(
    val title: String,
    val summary: String,
    val synonyms: List<String>,
    val page: SettingPage,
    val anchor: String,
    val level: SettingLevel = SettingLevel.BASIC
)

object SettingsSearch {
    fun settings(entries: List<SettingEntry> = SettingCatalog.entries): List<SearchItem> = entries.mapNotNull { entry ->
        val page = entry.page ?: return@mapNotNull null
        SearchItem(entry.title, entry.summary, entry.synonyms, page, entry.key, entry.level)
    }

    fun search(query: String, items: List<SearchItem>, shown: (String) -> String = { it }): List<SearchItem> {
        val wanted = query.trim()
        if (wanted.isEmpty()) return emptyList()
        return items.filter { item ->
            (listOf(item.title, item.summary) + item.synonyms).any {
                it.contains(wanted, ignoreCase = true) || shown(it).contains(wanted, ignoreCase = true)
            }
        }
    }
}

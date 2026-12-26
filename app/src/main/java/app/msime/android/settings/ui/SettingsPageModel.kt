package app.msime.android.settings.ui

import app.msime.android.settings.SettingCatalog
import app.msime.android.settings.SettingEntry
import app.msime.android.settings.SettingPage

sealed interface PageRow {
    data class Setting(val entry: SettingEntry) : PageRow

    data class External(val entry: ExternalEntry) : PageRow
}

data class Section(val title: String, val rows: List<PageRow>)

object SettingsPageModel {
    private const val DEFAULT_ORDER = 1000

    fun pages(external: List<ExternalEntry>): List<SettingPage> = SettingPage.values().filter { page ->
        page == SettingPage.ABOUT ||
            SettingCatalog.entries.any { it.page == page } ||
            external.any { it.item.page == page }
    }

    fun sections(
        page: SettingPage,
        external: List<ExternalEntry>,
        entries: List<SettingEntry> = SettingCatalog.entries
    ): List<Section> {
        val settings = entries.filter { it.page == page }
        val rows = settings.map { it.section to PageRow.Setting(it) } +
            external.filter { it.item.page == page }.sortedBy { it.order.takeIf { order -> order != DEFAULT_ORDER } }
                .map { it.section to PageRow.External(it) }
        return rows.groupBy({ it.first }, { it.second }).map { Section(it.key, it.value) }
    }
}

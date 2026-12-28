package app.msime.android.settings.ui

import app.msime.android.settings.SettingCatalog
import app.msime.android.settings.SettingEntry
import app.msime.android.settings.SettingLevel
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
        entries: List<SettingEntry> = SettingCatalog.entries,
        advanced: Boolean = false,
        anchor: String? = null
    ): List<Section> {
        fun listed(level: SettingLevel, key: String) = when (level) {
            SettingLevel.BASIC -> !advanced
            SettingLevel.ADVANCED -> advanced
            SettingLevel.SEARCH -> advanced && key == anchor
        }
        val settings = entries.filter { it.page == page && listed(it.level, it.key) }
            .map { it.section to PageRow.Setting(it) }
        val (leading, trailing) = external.filter { it.item.page == page && listed(it.item.level, it.item.anchor) }
            .sortedBy { it.order }
            .partition { it.order < 0 }
        fun rows(of: List<ExternalEntry>) = of.map { it.section to PageRow.External(it) }
        return (rows(leading) + settings + rows(trailing))
            .groupBy({ it.first }, { it.second })
            .map { Section(it.key, it.value) }
    }

    fun levelOf(anchor: String?, external: List<ExternalEntry>): SettingLevel =
        SettingCatalog.entries.firstOrNull { it.key == anchor }?.level
            ?: external.firstOrNull { it.item.anchor == anchor }?.item?.level
            ?: SettingLevel.BASIC
}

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
    private val byNeed = listOf(
        SettingPage.LANGUAGE,
        SettingPage.KEYBOARD,
        SettingPage.APPEARANCE,
        SettingPage.CANDIDATES,
        SettingPage.DATA,
        SettingPage.VOICE,
        SettingPage.ONLINE,
        SettingPage.HARDWARE,
        SettingPage.ABOUT
    )

    fun pages(external: List<ExternalEntry>): List<SettingPage> = byNeed.filter { page ->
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
            .map { it.section to PageRow.Setting(it) }
        val (leading, trailing) = external.filter { it.item.page == page }
            .sortedBy { it.order }
            .partition { it.order < 0 }
        fun rows(of: List<ExternalEntry>) = of.map { it.section to PageRow.External(it) }
        return (rows(leading) + settings + rows(trailing))
            .groupBy({ it.first }, { it.second })
            .map { Section(it.key, it.value) }
    }
}

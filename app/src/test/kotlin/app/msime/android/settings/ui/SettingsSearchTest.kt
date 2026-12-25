package app.msime.android.settings.ui

import app.msime.android.settings.SettingPage
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsSearchTest {
    private val external = listOf(
        SearchItem("工具栏", "", listOf("单手"), SettingPage.KEYBOARD, "toolbar"),
        SearchItem("Vim 应用", "", emptyList(), SettingPage.LANGUAGE, "vim"),
        SearchItem("输入统计", "", emptyList(), SettingPage.DATA, "statistics")
    )
    private val items = SettingsSearch.settings() + external

    private fun titles(query: String) = SettingsSearch.search(query, items).map { it.page to it.title }

    @Test
    fun theSpecifiedQueriesFindTheirRows() {
        assertEquals(true, SettingPage.LANGUAGE to "双拼方案" in titles("双拼"))
        assertEquals(true, SettingPage.KEYBOARD to "按键震动" in titles("震动"))
        assertEquals(true, SettingPage.KEYBOARD to "工具栏" in titles("单手"))
        assertEquals(true, SettingPage.LANGUAGE to "Vim 应用" in titles("vim"))
        assertEquals(emptyList<Any>(), titles("abcxyz"))
    }

    @Test
    fun aBlankQueryFindsNothing() {
        assertEquals(emptyList<Any>(), titles("  "))
    }

    @Test
    fun theSummaryAndSynonymsAreSearchedWithoutRegardToCase() {
        val item = SearchItem("标题", "Shift Lock", listOf("CapsKey"), SettingPage.KEYBOARD, "x")
        assertEquals(listOf(item), SettingsSearch.search("shift l", listOf(item)))
        assertEquals(listOf(item), SettingsSearch.search("capskey", listOf(item)))
    }

    @Test
    fun aTraditionalQueryMatchesTheTextAsShown() {
        val shown = { text: String -> text.replace("统计", "統計").replace("输入", "輸入") }
        assertEquals(listOf("输入统计"), SettingsSearch.search("統計", external, shown).map { it.title })
        assertEquals(listOf("输入统计"), SettingsSearch.search("统计", external, shown).map { it.title })
    }

    @Test
    fun everyShownSettingIsSearchableByItsTitle() {
        for (item in SettingsSearch.settings()) {
            assertEquals(item.title, true, item in SettingsSearch.search(item.title, items))
        }
    }
}

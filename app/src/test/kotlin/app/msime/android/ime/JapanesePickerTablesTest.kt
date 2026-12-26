package app.msime.android.ime

import app.msime.android.core.MsimeEngine
import org.junit.Assert.assertEquals
import org.junit.Test

class JapanesePickerTablesTest {
    private val tables = object : PickerTables {
        override fun emojiCategories() = listOf("表情")

        override fun emoji(category: Int) = listOf("😀")

        override fun kaomoji() = listOf("(^^)")

        override fun symbolGroups() = listOf("常用", "数学")

        override fun symbols(group: Int) = listOf(listOf("，"), listOf("＋"))[group]
    }
    private var mode = MsimeEngine.MODE_JAPANESE
    private val picker = JapanesePickerTables(tables, { mode }, { "日语标点" })

    @Test
    fun japaneseModePutsTheJapaneseMarksPageFirst() {
        assertEquals(listOf("日语标点", "常用", "数学"), picker.symbolGroups())
        val marks = picker.symbols(0)
        assertEquals(listOf("、", "。", "！", "？", "「", "」", "『", "』", "（", "）", "；", "：", "・", "〜"), marks.take(14))
        assertEquals(listOf("，"), picker.symbols(1))
        assertEquals(listOf("＋"), picker.symbols(2))
    }

    @Test
    fun otherModesKeepTheSymbolPagesAsTheyAre() {
        mode = MsimeEngine.MODE_CHINESE

        assertEquals(listOf("常用", "数学"), picker.symbolGroups())
        assertEquals(listOf("，"), picker.symbols(0))
        assertEquals(listOf("表情"), picker.emojiCategories())
        assertEquals(listOf("(^^)"), picker.kaomoji())
    }
}

package app.msime.android.services.voice.local

import org.junit.Assert.assertEquals
import org.junit.Test

class TranscriptTidyTest {
    private fun check(raw: String, shown: String) = assertEquals(shown, tidyTranscript(raw))

    @Test
    fun theSpecTableIsFollowedRowByRow() {
        check("今天 是 星期三.", "今天是星期三。")
        check("monday.Today", "monday. Today")
        check("A P I 接口", "API 接口")
        check("hello world", "hello world")
    }

    @Test
    fun spacesAroundChinesePunctuationAreRemoved() {
        check("好的 ， 明天 见 。 ", "好的，明天见。")
        check("他说 “ 可以 ”", "他说“可以”")
    }

    @Test
    fun halfWidthMarksAfterChineseBecomeFullWidth() {
        check("你好, 在吗?", "你好，在吗？")
        check("太好了 !", "太好了！")
        check("第三 . Today", "第三。Today")
    }

    @Test
    fun marksAfterLatinTextAndInsideNumbersStay() {
        check("version 3.5 is out.", "version 3.5 is out.")
        check("圆周率 3.14", "圆周率 3.14")
        check("see example.com", "see example.com")
    }

    @Test
    fun surroundingSpaceIsTrimmedAndBlankStaysEmpty() {
        check("  hello  ", "hello")
        check("   ", "")
    }

    @Test
    fun kanaJoinsLikeChineseAndKoreanKeepsItsSpaces() {
        check("きょう は", "きょうは")
        check("안녕 하세요", "안녕 하세요")
    }
}

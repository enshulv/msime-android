package app.msime.android.handwriting

import org.junit.Assert.assertEquals
import org.junit.Test

class CandidateOrderTest {
    private fun order(vararg raw: String) = orderCandidates(raw.toList())

    @Test
    fun emptyAndRepeatedEntriesAreDroppedAndHanComesFirst() {
        assertEquals(listOf("中", "国", "a", "b", "c"), order("a", "中", "", "b", "中", "国", "a", "c"))
    }

    @Test
    fun aHanCharacterBeyondTheTwelfthPlaceStillLeads() {
        val latin = ('a'..'l').map { it.toString() }
        assertEquals(listOf("字") + latin.take(11), orderCandidates(latin + "字"))
    }

    @Test
    fun orderInsideEachGroupIsKept() {
        assertEquals(listOf("甲", "乙", "x"), order("甲", "x", "乙"))
    }

    @Test
    fun theIdeographicZeroIsNotHan() {
        assertEquals(listOf("一", "〇"), order("〇", "一"))
    }

    @Test
    fun theThreeHanRangesAreRecognisedAtTheirEnds() {
        val han = listOf("\u3400", "\u4DBF", "\u4E00", "\u9FFF", "\uF900", "\uFAFF")
        val other = listOf("\u33FF", "\u4DC0", "\uA000", "\uFB00")
        assertEquals(han + other, orderCandidates(other + han))
    }

    @Test
    fun entriesOverTheByteLimitAreDropped() {
        val fits = "a".repeat(4096)
        assertEquals(listOf(fits), order("a".repeat(4097), "字".repeat(1366), fits))
    }
}

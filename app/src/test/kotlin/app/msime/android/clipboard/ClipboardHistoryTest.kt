package app.msime.android.clipboard

import app.msime.android.testing.FakeContext
import app.msime.android.testing.permit
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardHistoryTest {
    private val context = FakeContext()
    private val key = "clipboard_history_v1"
    private val values get() = context.preferences("msime_clipboard").values

    private fun encode(payload: String) = Base64.getEncoder().encodeToString(payload.toByteArray())

    private fun storedRecords(): List<String> =
        (values[key] as String).split("\n").map { String(Base64.getDecoder().decode(it), Charsets.UTF_8) }

    private fun seed(vararg payloads: String) {
        values[key] = payloads.joinToString("\n", transform = ::encode)
    }

    private fun history() = ClipboardHistory(context)

    @Test
    fun normalizeStripsOnlyTrailingNulAndCarriageReturn() {
        assertEquals("", ClipboardHistory.normalizeText(null))
        assertEquals("a\r\nb", ClipboardHistory.normalizeText("a\r\nb\r\u0000\r"))
        assertEquals("a\n", ClipboardHistory.normalizeText("a\n"))
        assertEquals(" a ", ClipboardHistory.normalizeText(" a "))
        assertEquals("", ClipboardHistory.normalizeText("\r\u0000"))
    }

    @Test
    fun normalizeCutsAtTenThousandCharactersWithoutSplittingPairs() {
        assertEquals(10000, ClipboardHistory.normalizeText("a".repeat(10001)).length)
        assertEquals(10000, ClipboardHistory.normalizeText("a".repeat(10000)).length)
        val pair = "\uD83D\uDE00"
        assertEquals("a".repeat(9999) + pair, ClipboardHistory.normalizeText("a".repeat(9999) + pair + "b"))
    }

    @Test
    fun validityFollowsJavaTrimRules() {
        assertFalse(ClipboardHistory.isValid(null))
        assertFalse(ClipboardHistory.isValid(""))
        assertFalse(ClipboardHistory.isValid(" \t\n\u0001"))
        assertTrue(ClipboardHistory.isValid("\u3000"))
        assertTrue(ClipboardHistory.isValid("\u00a0"))
        assertFalse(ClipboardHistory.isValid("a\u0000b"))
    }

    @Test
    fun validityBoundsCodePointsAndUtf8Bytes() {
        assertTrue(ClipboardHistory.isValid("a".repeat(10000)))
        assertFalse(ClipboardHistory.isValid("a".repeat(10001)))
        assertTrue(ClipboardHistory.isValid("\uD83D\uDE00".repeat(10000)))
        assertFalse(ClipboardHistory.isValid("\uD83D\uDE00".repeat(10001)))
    }

    @Test
    fun storedFormatIsBase64LinesOfFlagTimestampText() {
        seed("T\t5000000000000\told")
        val history = history()
        assertTrue(history.add(permit, "new\tline\ntwo\r"))
        assertEquals(listOf("T\t5000000000001\tnew\tline\ntwo", "T\t5000000000000\told"), storedRecords())
        assertTrue(history.setPinned("old", true))
        assertEquals(listOf("P\t5000000000000\told", "T\t5000000000001\tnew\tline\ntwo"), storedRecords())
    }

    @Test
    fun loadAcceptsLegacyAndMalformedRecords() {
        values[key] = listOf(
            encode("bare"),
            "",
            "!!!not-base64",
            encode("T\tnotanumber\tkept"),
            encode("P\tnotab"),
            encode("T\t7\t   "),
            encode("T\t9\tnine")
        ).joinToString("\n")
        val entries = history().entryList()
        assertEquals(listOf("notab", "nine", "bare", "kept"), entries.map { it.text })
        assertEquals(listOf(true, false, false, false), entries.map { it.pinned })
        assertEquals(listOf(0L, 9L, 0L, 0L), entries.map { it.timestampMs })
    }

    @Test
    fun addingAgainMovesToTheTopAndKeepsThePin() {
        seed("P\t2\tpinned", "T\t1\tother")
        val history = history()
        assertTrue(history.add(permit, "fresh"))
        assertTrue(history.add(permit, "pinned"))
        assertEquals(listOf("pinned", "fresh", "other"), history.entries())
        assertTrue(history.isPinned("pinned"))
        assertTrue(history.add(permit, "other"))
        assertEquals(listOf("pinned", "other", "fresh"), history.entries())
    }

    @Test
    fun rejectedTextIsNotStored() {
        val history = history()
        assertFalse(history.add(permit, "  "))
        assertFalse(history.add(permit, ""))
        assertEquals(emptyList<String>(), history.entries())
        assertTrue(values.isEmpty())
    }

    @Test
    fun limitDropsTheOldestUnpinnedAndNeverPinned() {
        seed("P\t1\tp1", "P\t2\tp2", "T\t3\tt3", "T\t4\tt4")
        val history = history()
        history.setLimit(3)
        assertEquals(listOf("p2", "p1", "t4"), history.entries())
        history.setLimit(1)
        assertEquals(listOf("p2", "p1"), history.entries())
        assertEquals(1, history.limit())
    }

    @Test
    fun nonPositiveLimitFallsBackToTheDefault() {
        val history = history()
        assertEquals(50, history.limit())
        history.setLimit(0)
        assertEquals(50, history.limit())
        history.setLimit(-4)
        assertEquals(50, history.limit())
    }

    @Test
    fun aFullHistoryMakesRoomForTheNewestEntry() {
        val history = history()
        repeat(55) { assertTrue(history.add(permit, "item $it")) }
        assertEquals(50, history.entries().size)
        assertEquals(listOf("item 54", "item 53"), history.entries().take(2))
        assertEquals("item 5", history.entries().last())
        assertTrue(history.setPinned("item 5", true))
        assertTrue(history.add(permit, "after pin"))
        assertEquals(listOf("item 5", "after pin", "item 54"), history.entries().take(3))
        assertEquals("item 7", history.entries().last())
    }

    @Test
    fun pinsThatFillTheLimitAreNeverEvictedForANewEntry() {
        seed("P\t1\tp1", "P\t2\tp2")
        val history = history()
        history.setLimit(2)
        history.add(permit, "new")
        assertEquals(listOf("p2", "p1"), history.entries())
    }

    @Test
    fun removePinAndClearReportWhetherTheEntryExists() {
        seed("T\t1\ta", "T\t2\tb")
        val history = history()
        assertFalse(history.remove("missing"))
        assertFalse(history.setPinned("missing", true))
        assertFalse(history.isPinned("missing"))
        assertTrue(history.setPinned("a", false))
        assertTrue(history.remove("a"))
        assertEquals(listOf("b"), history().entries())
        history.clear()
        assertEquals("", values[key])
        assertEquals(emptyList<String>(), history().entries())
    }

    @Test
    fun clearingFromThePanelKeepsThePinnedEntries() {
        val history = history()
        history.add(permit, "kept")
        history.add(permit, "gone")
        history.setPinned("kept", true)
        history.clear(keepPinned = true)
        assertEquals(listOf("kept"), history().entries())
    }

    @Test
    fun clearingThatKeepsPinnedEntriesSeesWhatAnotherInstancePinned() {
        val panel = history()
        panel.add(permit, "kept")
        history().setPinned("kept", true)
        panel.clear(keepPinned = true)
        assertEquals(listOf("kept"), history().entries())
    }

    @Test
    fun entryListIsACopy() {
        val history = history()
        history.add(permit, "a")
        val copy = history.entryList()
        history.clear()
        assertEquals(1, copy.size)
    }

    @Test
    fun entriesClearedElsewhereDoNotComeBack() {
        val keyboard = ClipboardHistory(context)
        keyboard.add(permit, "旧内容")
        ClipboardHistory(context).clear()
        keyboard.setLimit(50)
        assertEquals(emptyList<String>(), keyboard.entries())
        assertEquals(emptyList<String>(), ClipboardHistory(context).entries())
    }

    @Test
    fun aLimitThatDropsNothingDoesNotRewriteTheHistory() {
        seed("T\t1\tolder", "T\t2\tnewer")
        val stored = values[key]
        history().setLimit(50)
        assertEquals(stored, values[key])
    }

    @Test
    fun aLimitThatDropsEntriesIsWrittenBack() {
        seed("T\t2\tnewer", "T\t1\tolder")
        history().setLimit(1)
        assertEquals(listOf("T\t2\tnewer"), storedRecords())
    }
}

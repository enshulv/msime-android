package app.msime.android.ime

import app.msime.android.core.MsimeEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

internal class Spelling(val pinyin: Boolean, val shuangpinCodes: Boolean)

internal val FULL_PINYIN = Spelling(pinyin = true, shuangpinCodes = false)
internal val SHUANGPIN = Spelling(pinyin = true, shuangpinCodes = true)
internal val NOT_PINYIN = Spelling(pinyin = false, shuangpinCodes = false)

internal fun snapshot(
    raw: String,
    syllables: String = raw,
    spelling: Spelling = FULL_PINYIN,
    mode: Int = MsimeEngine.MODE_CHINESE,
    preedit: String = raw,
    helpcode: Boolean = false,
    inQuickMode: Boolean = false,
    version: Long = 1
) = CompositionSnapshot(
    version = version,
    spellsPinyin = spelling.pinyin,
    shuangpinCodes = spelling.shuangpinCodes,
    mode = mode,
    raw = raw,
    preedit = preedit,
    syllables = syllables.split(' ').filter { it.isNotEmpty() }.map {
        SnapshotSyllable(it.removeSuffix("?"), !it.endsWith("?"))
    },
    helpcode = helpcode,
    inQuickMode = inQuickMode
)

class RequestRulesTest {
    private val cloud = { s: CompositionSnapshot -> RequestRules.cloudText(s) }

    @Test
    fun theSpecificationTableForTheCloud() {
        assertEquals("ni'hao", cloud(snapshot("nihao", "ni hao")))
        assertEquals("qi'e'huan", cloud(snapshot("qi'e'huan", "qi e huan")))
        assertEquals("nue'dai", cloud(snapshot("nvedai", "nve dai")))
        assertEquals("lue", cloud(snapshot("lve", "lve")))
        assertEquals("nv", cloud(snapshot("nv", "nv")))
        assertEquals("ni'hao", cloud(snapshot("nihc", "ni hao", SHUANGPIN)))
        assertNull(cloud(snapshot("nih", "ni h?", SHUANGPIN)))
        assertEquals("ni'h", cloud(snapshot("nih", "ni h?")))
        assertEquals("n'h", cloud(snapshot("nh", "n? h?")))
        assertNull(cloud(snapshot("ggtt", "", NOT_PINYIN)))
    }

    @Test
    fun aShuangpinCompositionMustEndOnALetterOrSemicolon() {
        assertEquals("ying", cloud(snapshot("y;", "ying", SHUANGPIN)))
        assertNull(cloud(snapshot("ni'", "ni", SHUANGPIN)))
    }

    @Test
    fun nothingIsSentForHelpcodesLocalModesEnglishOrZhuyin() {
        assertNull(cloud(snapshot("nihao", "ni hao", helpcode = true)))
        assertNull(cloud(snapshot("vv", "", inQuickMode = true)))
        assertNull(cloud(snapshot("nihao", "ni hao", mode = MsimeEngine.MODE_ENGLISH)))
        assertNull(cloud(snapshot("ru", "ru", NOT_PINYIN)))
        assertNull(cloud(snapshot("", "")))
        assertNull(cloud(snapshot("123", "")))
    }

    @Test
    fun nineKeyGridsSendTheReadingLine() {
        assertEquals("ni'h", cloud(snapshot("644", "ni h?", FULL_PINYIN)))
        assertNull(cloud(snapshot("2", "", FULL_PINYIN)))
        assertNull(cloud(snapshot("2", "2", FULL_PINYIN)))
    }

    @Test
    fun japaneseSendsTheRomajiOnlyWhenTheWholeStringConverts() {
        fun japanese(raw: String, preedit: String) =
            cloud(snapshot(raw, "", mode = MsimeEngine.MODE_JAPANESE, preedit = preedit, inQuickMode = true))
        assertEquals("nihon", japanese("nihon", "にほん"))
        assertEquals("ra-menn", japanese("ra-menn", "らーめん"))
        assertNull(japanese("nihongk", "にほんgk"))
        assertNull(japanese("k", "k"))
        assertNull(japanese("", ""))
    }

    @Test
    fun aiNeedsCompleteSyllablesInAPinyinScheme() {
        val ai = { s: CompositionSnapshot -> RequestRules.aiSyllables(s) }
        assertEquals(listOf("ni", "hao"), ai(snapshot("nihao", "ni hao")))
        assertEquals(listOf("ni", "hao"), ai(snapshot("nihc", "ni hao", SHUANGPIN)))
        assertEquals(listOf("ni", "hao"), ai(snapshot("64426", "ni hao", FULL_PINYIN)))
        assertNull(ai(snapshot("nih", "ni h?")))
        assertNull(ai(snapshot("nihao", "ni hao", helpcode = true)))
        assertNull(ai(snapshot("vv", "", inQuickMode = true)))
        assertNull(ai(snapshot("nihao", "ni hao", mode = MsimeEngine.MODE_ENGLISH)))
        assertNull(ai(snapshot("nihon", "ni hon", mode = MsimeEngine.MODE_JAPANESE)))
        assertNull(ai(snapshot("ggtt", "gg", NOT_PINYIN)))
        assertNull(ai(snapshot("ru", "ru", NOT_PINYIN)))
        assertNull(ai(snapshot("", "")))
    }
}

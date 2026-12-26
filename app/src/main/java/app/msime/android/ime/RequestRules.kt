package app.msime.android.ime

import app.msime.android.core.MsimeEngine

object RequestRules {
    fun cloudText(snapshot: CompositionSnapshot): String? {
        if (snapshot.raw.isEmpty() || snapshot.helpcode) return null
        if (snapshot.mode == MsimeEngine.MODE_JAPANESE) return romaji(snapshot)
        if (snapshot.mode != MsimeEngine.MODE_CHINESE || snapshot.inQuickMode) return null
        if (!snapshot.spellsPinyin || snapshot.syllables.isEmpty()) return null
        if (snapshot.shuangpinCodes && !isWholeShuangpin(snapshot)) return null
        if (!snapshot.syllables.all { syllable -> syllable.text.all { it in 'a'..'z' } }) return null
        return snapshot.syllables.joinToString("'") { UMLAUT_SPELLINGS[it.text] ?: it.text }
    }

    fun aiSyllables(snapshot: CompositionSnapshot): List<String>? {
        if (snapshot.mode != MsimeEngine.MODE_CHINESE || snapshot.helpcode || snapshot.inQuickMode) return null
        if (!snapshot.spellsPinyin || snapshot.syllables.isEmpty()) return null
        if (!snapshot.syllables.all { it.complete }) return null
        return snapshot.syllables.map { it.text }
    }

    private fun isWholeShuangpin(snapshot: CompositionSnapshot): Boolean {
        val last = snapshot.raw.last()
        return (last in 'a'..'z' || last in 'A'..'Z' || last == ';') && snapshot.syllables.all { it.complete }
    }

    private fun romaji(snapshot: CompositionSnapshot): String? =
        snapshot.raw.takeUnless { snapshot.preedit.any { it in 'a'..'z' || it in 'A'..'Z' } }

    private val UMLAUT_SPELLINGS = mapOf("nve" to "nue", "lve" to "lue")
}

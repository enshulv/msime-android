package app.msime.android.ime

import android.icu.text.Transliterator
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.EngineScheme
import app.msime.android.engine.shuangpinCodes
import app.msime.android.engine.spellsPinyin
import app.msime.android.services.ai.PoolEntry

fun MsimeEngine.snapshot(scheme: EngineScheme, mode: Int): CompositionSnapshot? {
    if (!composing()) return null
    val reading = reading()
    return CompositionSnapshot(
        version = reading.version,
        spellsPinyin = scheme.spellsPinyin,
        shuangpinCodes = scheme.shuangpinCodes,
        mode = mode,
        raw = raw(),
        preedit = preedit(),
        syllables = reading.syllables.map { SnapshotSyllable(it.text, it.complete) },
        helpcode = reading.hasHelpcode,
        inQuickMode = reading.takenByQuickMode
    )
}

class EngineSuggestionSink(
    private val engine: () -> MsimeEngine,
    private val browsing: () -> Boolean,
    private val changed: () -> Unit
) : SuggestionSink {
    override fun busy(): Boolean = browsing()

    override fun candidates(): List<PoolEntry> = engine().candidates().map { PoolEntry(it.text, it.source) }

    override fun submit(version: Long, source: String, text: String, annotation: String, placement: Int) {
        if (engine().submitCandidate(version, source, text, annotation, placement)) changed()
    }

    override fun promote(version: Long, chosen: String, pool: List<String>) {
        if (engine().promoteCandidate(version, chosen, pool)) changed()
    }
}

fun simplifiedChinese(): (String) -> String {
    val transliterator by lazy { Transliterator.getInstance("Traditional-Simplified") }
    return { transliterator.transliterate(it) }
}

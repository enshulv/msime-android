package app.msime.android.ime

class SnapshotSyllable(val text: String, val complete: Boolean)

class CompositionSnapshot(
    val version: Long,
    val spellsPinyin: Boolean,
    val shuangpinCodes: Boolean,
    val mode: Int,
    val raw: String,
    val preedit: String,
    val syllables: List<SnapshotSyllable>,
    val helpcode: Boolean,
    val inQuickMode: Boolean
)

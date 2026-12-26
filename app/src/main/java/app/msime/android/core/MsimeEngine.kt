package app.msime.android.core

import app.msime.android.engine.Departure
import app.msime.android.engine.EngineScheme
import app.msime.android.engine.EngineWrites
import app.msime.android.engine.NativeHandle
import app.msime.android.engine.bindHostServices
import app.msime.android.engine.leave
import app.msime.android.engine.phraseLabel
import app.msime.android.engine.shownShortened
import app.msime.android.privacy.RecordPermit

class MsimeEngine : AutoCloseable {
    class Candidate internal constructor(
        @JvmField val text: String,
        @JvmField val annotation: String,
        @JvmField val source: String,
        @JvmField val consumed: Int,
        @JvmField val marked: Boolean = false
    ) {
        val label: String
            get() = when {
                shownShortened(source) -> phraseLabel(text)
                marked -> "$text*"
                else -> text
            }
    }

    private val owned = NativeHandle(nativeCreate())

    var mode = MODE_CHINESE
        private set
    var scheme = EngineScheme.QUANPIN
        private set

    @Volatile
    var listChanged: () -> Unit = {}

    init {
        bindHostServices()
    }

    internal fun <T> withHandle(block: (Long) -> T): T = owned.use(block)

    fun init(pinyinDict: String, englishDict: String, userDataDir: String): Boolean =
        withHandle { nativeInit(it, pinyinDict, englishDict, userDataDir) }

    fun importUserDictionary(legacyPath: String): Boolean = withHandle { nativeImportUserDictionary(it, legacyPath) }
    fun unimportedUserLines(): Int = withHandle { nativeUnimportedUserLines(it) }

    fun importQuickPhrases(lines: String): Boolean = withHandle { nativeImportQuickPhrases(it, lines) }

    fun loadWubi(wubiDict: String): Boolean = withHandle { nativeLoadWubi(it, wubiDict) }

    fun loadZhuyin(zhuyinDict: String): Boolean = withHandle { nativeLoadZhuyin(it, zhuyinDict) }

    fun setHelpcode(helpcodePath: String): Boolean = withHandle {
        EngineWrites.record { "helpcode $helpcodePath" }
        nativeSetHelpcode(it, helpcodePath)
    }

    fun setScheme(value: EngineScheme) = withHandle {
        EngineWrites.record { "scheme ${value.id}" }
        scheme = value
        nativeSetScheme(it, value.id)
    }

    fun setShuangpin(index: Int) = withHandle {
        EngineWrites.record { "shuangpin $index" }
        nativeSetShuangpin(it, index)
    }

    fun setGrid(grid: Int) = withHandle {
        EngineWrites.record { "grid $grid" }
        nativeSetGrid(it, grid)
    }

    fun setMode(value: Int) = withHandle {
        EngineWrites.record { "mode $value" }
        mode = value
        nativeSetMode(it, value)
    }

    fun setFuzzy(rules: Int) = withHandle {
        EngineWrites.record { "fuzzy $rules" }
        nativeSetFuzzy(it, rules)
    }

    fun setOption(option: Int, value: Boolean) = withHandle {
        EngineWrites.record { "option $option $value" }
        nativeSetOption(it, option, value)
    }

    fun getOption(option: Int): Boolean = withHandle { nativeGetOption(it, option) }

    fun setOptionByKey(key: String, value: Int): Boolean = withHandle {
        EngineWrites.record { "key $key $value" }
        nativeSetOptionByKey(it, key, value)
    }

    fun getOptionByKey(key: String): Int? = withHandle {
        val out = IntArray(1)
        if (nativeGetOptionByKey(it, key, out)) out[0] else null
    }

    fun setOptionText(key: String, value: String): Boolean = withHandle {
        EngineWrites.record { "text $key $value" }
        nativeSetOptionText(it, key, value)
    }

    fun getOptionText(key: String): String? = withHandle { nativeGetOptionText(it, key) }

    fun compositionVersion(): Long = withHandle { nativeCompositionVersion(it) }

    fun submitCandidate(version: Long, source: String, text: String, annotation: String, placement: Int): Boolean =
        withHandle { nativeSubmitCandidate(it, version, source, text, annotation, placement) }

    fun withdrawCandidate(version: Long, source: String): Boolean =
        withHandle { nativeWithdrawCandidate(it, version, source) }

    fun promoteCandidate(version: Long, chosen: String, pool: List<String>): Boolean =
        submitCandidate(version, "jev", chosen, pool.joinToString(" "), PLACEMENT_PROMOTE)

    fun newInput() {
        leave(Departure.NEW_INPUT)
    }

    fun reading(): CompositionReading = withHandle {
        val version = nativeCompositionVersion(it)
        val syllables = nativeReadingSyllables(it)
        val flags = nativeReadingFlags(it)
        CompositionReading(
            syllables.mapIndexed { index, text -> Syllable(text, flags[index + 2]) },
            flags[0],
            flags[1],
            version
        )
    }

    fun inputLetter(ch: Char): KeyResult = withHandle { keyResult(nativeInputLetter(it, ch)) }

    fun inputLetterAsTyped(ch: Char): KeyResult = withHandle { keyResult(nativeInputLetterAsTyped(it, ch)) }

    fun inputDigit(ch: Char): KeyResult = withHandle { keyResult(nativeInputDigit(it, ch)) }

    fun setRaw(raw: String) = withHandle { nativeSetRaw(it, raw) }

    fun backspace(): Boolean = withHandle { nativeBackspace(it) }

    fun preedit(): String = withHandle { nativePreedit(it) }

    fun raw(): String = withHandle { nativeRaw(it) }

    fun composing(): Boolean = withHandle { nativeComposing(it) }

    fun candidates(): List<Candidate> = withHandle { parseCandidates(nativeCandidates(it)) }

    fun select(index: Int): String = withHandle { nativeSelect(it, index) }

    fun selectHan(index: Int, last: Boolean): String = withHandle { nativeSelectHan(it, index, last) }

    fun space(): String = withHandle { nativeSpace(it) }

    fun deleteCandidate(permit: RecordPermit, text: String): Boolean =
        permit.current && withHandle { nativeDeleteCandidate(it, text) }

    fun pinCandidate(permit: RecordPermit, text: String): Boolean =
        permit.current && withHandle { nativePinCandidate(it, text) }

    fun addUserWord(permit: RecordPermit, key: String, text: String): Boolean =
        permit.current && withHandle { nativeAddUserWord(it, key, text) }

    fun punctuation(ch: Char): String = withHandle { nativePunctuation(it, ch) }

    fun saveUserDictionary() = withHandle { nativeSaveUserDictionary(it) }

    fun addQuickPhrase(code: String, text: String) = withHandle { nativeAddQuickPhrase(it, code, text) }

    fun quickPhrases(): Array<String> = withHandle { nativeQuickPhrases(it) }

    fun removeQuickPhrase(text: String): Boolean = withHandle { nativeRemoveQuickPhrase(it, text) }

    fun userWords(): Array<String> = withHandle { nativeUserWords(it) }

    fun removeUserWord(text: String): Boolean = withHandle { nativeRemoveUserWord(it, text) }

    fun queryEmoji(keyword: String, limit: Int): Array<String> = withHandle { nativeQueryEmoji(it, keyword, limit) }

    fun queryKaomoji(keyword: String, limit: Int): Array<String> = withHandle { nativeQueryKaomoji(it, keyword, limit) }

    fun querySymbols(keyword: String, limit: Int): Array<String> = withHandle { nativeQuerySymbols(it, keyword, limit) }

    fun emojiCategoryCount(): Int = withHandle { nativeEmojiCategoryCount() }

    fun emojiCategoryName(index: Int): String = withHandle { nativeEmojiCategoryName(index) }

    fun queryEmojiCategory(category: Int, limit: Int): Array<String> =
        withHandle { nativeQueryEmojiCategory(it, category, limit) }

    fun symbolGroupCount(): Int = withHandle { nativeSymbolGroupCount() }

    fun symbolGroupName(group: Int): String = withHandle { nativeSymbolGroupName(group) }

    fun symbolGroupItems(group: Int): Array<String> = withHandle { nativeSymbolGroupItems(group) }

    fun userDataReadable(): Boolean = withHandle { nativeUserDataReadable(it) }

    val closed: Boolean get() = withHandle { it == 0L }

    override fun close() = owned.release(::nativeDestroy)

    class KeyResult internal constructor(val accepted: Boolean, val commit: String)

    class Syllable internal constructor(val text: String, val complete: Boolean)

    class CompositionReading internal constructor(
        val syllables: List<Syllable>,
        val hasHelpcode: Boolean,
        val takenByQuickMode: Boolean,
        val version: Long
    )

    companion object {
        const val PLACEMENT_SECOND = 0
        const val PLACEMENT_PAGE_END = 1
        const val PLACEMENT_PROMOTE = 2

        const val OPT_JIANPIN = 1
        const val OPT_SENTENCE = 2
        const val OPT_PREFIX_COMPLETION = 3
        const val OPT_ENGLISH_MIX = 4
        const val OPT_MIXED_EMOJI = 5
        const val OPT_MIXED_KAOMOJI = 6
        const val OPT_MIXED_DATE_TIME = 7
        const val OPT_MIXED_QUICK_PHRASE = 8
        const val OPT_V_MODE = 9
        const val OPT_LEARNING = 10
        const val OPT_CHINESE_PUNCTUATION = 11
        const val OPT_FULL_WIDTH = 12
        const val OPT_TRADITIONAL = 13
        const val OPT_PAIRED_PUNCTUATION = 14
        const val OPT_UPPERCASE_LITERAL = 15
        const val OPT_NINE_KEY_ENGLISH = 16
        const val OPT_HELPCODE = 17

        const val MODE_CHINESE = 0
        const val MODE_ENGLISH = 1
        const val MODE_JAPANESE = 2

        const val GRID_NINE_KEY = 0
        const val GRID_FOURTEEN_KEY = 1
        const val GRID_EIGHTEEN_KEY = 2

        init {
            System.loadLibrary("msime")
        }

        @JvmStatic private external fun nativeCreate(): Long

        @JvmStatic private external fun nativeDestroy(handle: Long)

        @JvmStatic private external fun nativeInit(handle: Long, pinyin: String, english: String, user: String): Boolean

        @JvmStatic private external fun nativeLoadWubi(handle: Long, path: String): Boolean

        @JvmStatic private external fun nativeLoadZhuyin(handle: Long, path: String): Boolean

        @JvmStatic private external fun nativeSetHelpcode(handle: Long, path: String): Boolean

        @JvmStatic private external fun nativeSetScheme(handle: Long, scheme: Int)

        @JvmStatic private external fun nativeSetShuangpin(handle: Long, index: Int)

        @JvmStatic private external fun nativeSetGrid(handle: Long, grid: Int)

        @JvmStatic private external fun nativeSetMode(handle: Long, mode: Int)

        @JvmStatic private external fun nativeSetFuzzy(handle: Long, rules: Int)

        @JvmStatic private external fun nativeSetOption(handle: Long, option: Int, value: Boolean)

        @JvmStatic private external fun nativeGetOption(handle: Long, option: Int): Boolean

        @JvmStatic private external fun nativeSetOptionByKey(handle: Long, key: String, value: Int): Boolean

        @JvmStatic private external fun nativeGetOptionByKey(handle: Long, key: String, out: IntArray): Boolean

        @JvmStatic private external fun nativeSetOptionText(handle: Long, key: String, value: String): Boolean

        @JvmStatic private external fun nativeGetOptionText(handle: Long, key: String): String?

        @JvmStatic private external fun nativeCompositionVersion(handle: Long): Long

        @JvmStatic
        private external fun nativeSubmitCandidate(
            handle: Long,
            version: Long,
            source: String,
            text: String,
            annotation: String,
            placement: Int
        ): Boolean

        @JvmStatic private external fun nativeWithdrawCandidate(handle: Long, version: Long, source: String): Boolean

        @JvmStatic private external fun nativeReadingSyllables(handle: Long): Array<String>

        @JvmStatic private external fun nativeReadingFlags(handle: Long): BooleanArray

        @JvmStatic private external fun nativeInputLetter(handle: Long, ch: Char): String?

        @JvmStatic private external fun nativeInputLetterAsTyped(handle: Long, ch: Char): String?

        @JvmStatic private external fun nativeInputDigit(handle: Long, ch: Char): String?

        @JvmStatic private external fun nativeSetRaw(handle: Long, raw: String)

        @JvmStatic private external fun nativeBackspace(handle: Long): Boolean

        @JvmStatic private external fun nativePreedit(handle: Long): String

        @JvmStatic private external fun nativeRaw(handle: Long): String

        @JvmStatic private external fun nativeComposing(handle: Long): Boolean

        @JvmStatic private external fun nativeCandidates(handle: Long): Array<String>

        @JvmStatic private external fun nativeSelect(handle: Long, index: Int): String

        @JvmStatic private external fun nativeSelectHan(handle: Long, index: Int, last: Boolean): String

        @JvmStatic private external fun nativeSpace(handle: Long): String

        @JvmStatic private external fun nativeDeleteCandidate(handle: Long, text: String): Boolean

        @JvmStatic private external fun nativePinCandidate(handle: Long, text: String): Boolean

        @JvmStatic private external fun nativeAddUserWord(handle: Long, key: String, text: String): Boolean

        @JvmStatic private external fun nativePunctuation(handle: Long, ch: Char): String

        @JvmStatic private external fun nativeUserDataReadable(handle: Long): Boolean

        @JvmStatic private external fun nativeImportUserDictionary(handle: Long, legacyPath: String): Boolean

        @JvmStatic private external fun nativeUnimportedUserLines(handle: Long): Int

        @JvmStatic private external fun nativeImportQuickPhrases(handle: Long, lines: String): Boolean

        @JvmStatic private external fun nativeSaveUserDictionary(handle: Long)

        @JvmStatic private external fun nativeAddQuickPhrase(handle: Long, code: String, text: String)

        @JvmStatic private external fun nativeQuickPhrases(handle: Long): Array<String>

        @JvmStatic private external fun nativeRemoveQuickPhrase(handle: Long, text: String): Boolean

        @JvmStatic private external fun nativeUserWords(handle: Long): Array<String>

        @JvmStatic private external fun nativeRemoveUserWord(handle: Long, text: String): Boolean

        @JvmStatic private external fun nativeQueryEmoji(handle: Long, keyword: String, limit: Int): Array<String>

        @JvmStatic private external fun nativeQueryKaomoji(handle: Long, keyword: String, limit: Int): Array<String>

        @JvmStatic private external fun nativeQuerySymbols(handle: Long, keyword: String, limit: Int): Array<String>

        @JvmStatic private external fun nativeEmojiCategoryCount(): Int

        @JvmStatic private external fun nativeEmojiCategoryName(index: Int): String

        @JvmStatic private external fun nativeQueryEmojiCategory(handle: Long, category: Int, limit: Int): Array<String>

        @JvmStatic private external fun nativeSymbolGroupCount(): Int

        @JvmStatic private external fun nativeSymbolGroupName(group: Int): String

        @JvmStatic private external fun nativeSymbolGroupItems(group: Int): Array<String>
    }
}

internal fun parseCandidates(fields: Array<String>): List<MsimeEngine.Candidate> =
    fields.asList().chunked(5).map { MsimeEngine.Candidate(it[0], it[1], it[2], it[3].toInt(), it[4] == "1") }

private fun keyResult(commit: String?): MsimeEngine.KeyResult = MsimeEngine.KeyResult(commit != null, commit.orEmpty())

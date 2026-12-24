package app.msime.android.core

class MsimeEngine : AutoCloseable {
    class Candidate internal constructor(
        @JvmField val text: String,
        @JvmField val annotation: String,
        @JvmField val source: String,
        @JvmField val consumed: Int
    )

    private var nativeHandle: Long = nativeCreate()

    @Synchronized
    fun init(pinyinDict: String, englishDict: String, userDict: String): Boolean =
        nativeInit(nativeHandle, pinyinDict, englishDict, userDict)

    @Synchronized
    fun loadWubi(wubiDict: String): Boolean = nativeLoadWubi(nativeHandle, wubiDict)

    @Synchronized
    fun loadZhuyin(zhuyinDict: String): Boolean = nativeLoadZhuyin(nativeHandle, zhuyinDict)

    @Synchronized
    fun setHelpcode(helpcodePath: String): Boolean = nativeSetHelpcode(nativeHandle, helpcodePath)

    @Synchronized
    fun setScheme(scheme: Int) = nativeSetScheme(nativeHandle, scheme)

    @Synchronized
    fun setShuangpin(index: Int) = nativeSetShuangpin(nativeHandle, index)

    @Synchronized
    fun setGrid(grid: Int) = nativeSetGrid(nativeHandle, grid)

    @Synchronized
    fun setMode(mode: Int) = nativeSetMode(nativeHandle, mode)

    @Synchronized
    fun setFuzzy(rules: Int) = nativeSetFuzzy(nativeHandle, rules)

    @Synchronized
    fun setOption(option: Int, value: Boolean) = nativeSetOption(nativeHandle, option, value)

    @Synchronized
    fun getOption(option: Int): Boolean = nativeGetOption(nativeHandle, option)

    @Synchronized
    fun setOptionByKey(key: String, value: Int): Boolean = nativeSetOptionByKey(nativeHandle, key, value)

    @Synchronized
    fun getOptionByKey(key: String): Int? {
        val out = IntArray(1)
        return if (nativeGetOptionByKey(nativeHandle, key, out)) out[0] else null
    }

    @Synchronized
    fun setOptionText(key: String, value: String): Boolean = nativeSetOptionText(nativeHandle, key, value)

    @Synchronized
    fun getOptionText(key: String): String? = nativeGetOptionText(nativeHandle, key)

    @Synchronized
    fun compositionVersion(): Long = nativeCompositionVersion(nativeHandle)

    @Synchronized
    fun submitCandidate(version: Long, source: String, text: String, annotation: String, priority: Int): Boolean =
        nativeSubmitCandidate(nativeHandle, version, source, text, annotation, priority)

    @Synchronized
    fun inputLetter(ch: Char): Boolean = nativeInputLetter(nativeHandle, ch)

    @Synchronized
    fun inputDigit(ch: Char): Boolean = nativeInputDigit(nativeHandle, ch)

    @Synchronized
    fun setRaw(raw: String) = nativeSetRaw(nativeHandle, raw)

    @Synchronized
    fun backspace(): Boolean = nativeBackspace(nativeHandle)

    @Synchronized
    fun clear() = nativeClear(nativeHandle)

    @Synchronized
    fun preedit(): String = nativePreedit(nativeHandle)

    @Synchronized
    fun raw(): String = nativeRaw(nativeHandle)

    @Synchronized
    fun composing(): Boolean = nativeComposing(nativeHandle)

    @Synchronized
    fun candidates(): List<Candidate> {
        val raw = nativeCandidates(nativeHandle)
        val list = ArrayList<Candidate>(raw.size)
        for (entry in raw) {
            val parts = entry.split('\u001f')
            val text = if (parts.size > 0) parts[0] else ""
            val annotation = if (parts.size > 1) parts[1] else ""
            val source = if (parts.size > 2) parts[2] else ""
            var consumed = 0
            if (parts.size > 3) {
                try {
                    consumed = parts[3].toInt()
                } catch (ignored: NumberFormatException) {
                }
            }
            list.add(Candidate(text, annotation, source, consumed))
        }
        return list
    }

    @Synchronized
    fun select(index: Int): String = nativeSelect(nativeHandle, index)

    @Synchronized
    fun commitRaw(): String = nativeCommitRaw(nativeHandle)

    @Synchronized
    fun space(): String = nativeSpace(nativeHandle)

    @Synchronized
    fun deleteCandidate(text: String): Boolean = nativeDeleteCandidate(nativeHandle, text)

    @Synchronized
    fun pinCandidate(text: String): Boolean = nativePinCandidate(nativeHandle, text)

    @Synchronized
    fun addUserWord(key: String, text: String): Boolean = nativeAddUserWord(nativeHandle, key, text)

    @Synchronized
    fun punctuation(ch: Char): String = nativePunctuation(nativeHandle, ch)

    @Synchronized
    fun closingPair(ch: Char): String = nativeClosingPair(nativeHandle, ch)

    @Synchronized
    fun saveUserDictionary() = nativeSaveUserDictionary(nativeHandle)

    @Synchronized
    fun setContext(context: String) = nativeSetContext(nativeHandle, context)

    @Synchronized
    fun addQuickPhrase(code: String, text: String) = nativeAddQuickPhrase(nativeHandle, code, text)

    @Synchronized
    fun quickPhrases(): Array<String> = nativeQuickPhrases(nativeHandle)

    @Synchronized
    fun removeQuickPhrase(text: String): Boolean = nativeRemoveQuickPhrase(nativeHandle, text)

    @Synchronized
    fun userWords(): Array<String> = nativeUserWords(nativeHandle)

    @Synchronized
    fun removeUserWord(text: String): Boolean = nativeRemoveUserWord(nativeHandle, text)

    @Synchronized
    fun queryEmoji(keyword: String, limit: Int): Array<String> = nativeQueryEmoji(nativeHandle, keyword, limit)

    @Synchronized
    fun queryKaomoji(keyword: String, limit: Int): Array<String> = nativeQueryKaomoji(nativeHandle, keyword, limit)

    @Synchronized
    fun querySymbols(keyword: String, limit: Int): Array<String> = nativeQuerySymbols(nativeHandle, keyword, limit)

    @Synchronized
    fun emojiCategoryCount(): Int = nativeEmojiCategoryCount()

    @Synchronized
    fun emojiCategoryName(index: Int): String = nativeEmojiCategoryName(index)

    @Synchronized
    fun queryEmojiCategory(category: Int, limit: Int): Array<String> =
        nativeQueryEmojiCategory(nativeHandle, category, limit)

    @Synchronized
    fun symbolGroupCount(): Int = nativeSymbolGroupCount()

    @Synchronized
    fun symbolGroupName(group: Int): String = nativeSymbolGroupName(group)

    @Synchronized
    fun symbolGroupItems(group: Int): Array<String> = nativeSymbolGroupItems(group)

    @Synchronized
    override fun close() {
        if (nativeHandle != 0L) {
            nativeDestroy(nativeHandle)
            nativeHandle = 0
        }
    }

    companion object {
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

        const val SCHEME_QUANPIN = 0
        const val SCHEME_SHUANGPIN = 1
        const val SCHEME_NINE_KEY = 2
        const val SCHEME_WUBI = 3
        const val SCHEME_ZHUYIN = 4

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
            priority: Int
        ): Boolean

        @JvmStatic private external fun nativeInputLetter(handle: Long, ch: Char): Boolean

        @JvmStatic private external fun nativeInputDigit(handle: Long, ch: Char): Boolean

        @JvmStatic private external fun nativeSetRaw(handle: Long, raw: String)

        @JvmStatic private external fun nativeBackspace(handle: Long): Boolean

        @JvmStatic private external fun nativeClear(handle: Long)

        @JvmStatic private external fun nativePreedit(handle: Long): String

        @JvmStatic private external fun nativeRaw(handle: Long): String

        @JvmStatic private external fun nativeComposing(handle: Long): Boolean

        @JvmStatic private external fun nativeCandidates(handle: Long): Array<String>

        @JvmStatic private external fun nativeSelect(handle: Long, index: Int): String

        @JvmStatic private external fun nativeCommitRaw(handle: Long): String

        @JvmStatic private external fun nativeSpace(handle: Long): String

        @JvmStatic private external fun nativeDeleteCandidate(handle: Long, text: String): Boolean

        @JvmStatic private external fun nativePinCandidate(handle: Long, text: String): Boolean

        @JvmStatic private external fun nativeAddUserWord(handle: Long, key: String, text: String): Boolean

        @JvmStatic private external fun nativePunctuation(handle: Long, ch: Char): String

        @JvmStatic private external fun nativeClosingPair(handle: Long, ch: Char): String

        @JvmStatic private external fun nativeSaveUserDictionary(handle: Long)

        @JvmStatic private external fun nativeSetContext(handle: Long, context: String)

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

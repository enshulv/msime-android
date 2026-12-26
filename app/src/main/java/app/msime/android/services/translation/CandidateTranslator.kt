package app.msime.android.services.translation

import app.msime.android.data.CustomTranslations

fun interface WordTable {
    fun lookup(word: String, limit: Int): List<String>
}

data class CandidateTranslation(val translation: String?, val phonetic: String?, val phoneticFirst: Boolean) {
    fun comment(annotation: String): String {
        val sound = phonetic?.let { "/$it/" }
        val own = if (phoneticFirst) listOf(sound, translation) else listOf(translation, sound)
        return (listOf(annotation.ifEmpty { null }) + own).filterNotNull().joinToString(" ")
    }
}

class CandidateTranslator(
    private val preferences: () -> TranslationPreferences,
    private val custom: CustomTranslations,
    private val chineseGloss: WordTable,
    private val englishGloss: WordTable,
    private val phonetics: WordTable,
    private val online: OnlineTranslator,
    private val simplified: (String) -> String,
    private val japanese: () -> Boolean
) {
    private class Style(
        val on: Boolean,
        val showPos: Boolean,
        val singleSense: Boolean,
        val phonetics: Boolean,
        val provider: String,
        val target: String
    )

    private class Found(val gloss: String, val local: Boolean)

    fun annotations(visible: List<VisibleCandidate>): List<CandidateTranslation?> {
        val current = preferences()
        return visible.map { candidate -> query(candidate)?.let { annotation(it, style(current, it.direction)) } }
    }

    fun show(visible: List<VisibleCandidate>) {
        val current = preferences()
        val missing = visible.mapNotNull { candidate ->
            val query = query(candidate) ?: return@mapNotNull null
            val style = style(current, query.direction)
            if (!style.on || style.provider == NO_PROVIDER || local(query, style.target) != null) {
                null
            } else {
                Wanted(query, style.provider, style.target)
            }
        }
        online.want(missing, visible to current)
    }

    fun senses(candidate: VisibleCandidate): List<String> {
        val query = query(candidate) ?: return emptyList()
        val style = style(preferences(), query.direction)
        if (!style.on) return emptyList()
        return find(query, style)?.let { Gloss.senses(it.gloss) }.orEmpty()
    }

    fun dictionaryEntry(candidate: VisibleCandidate): String? =
        query(candidate)?.let { custom.lookup(it.word) ?: builtIn(it) }

    fun hasDictionaryEntry(candidate: VisibleCandidate): Boolean = dictionaryEntry(candidate) != null

    private fun query(candidate: VisibleCandidate) = translationQuery(candidate, japanese(), simplified)

    private fun style(current: TranslationPreferences, direction: Direction) = when (direction) {
        Direction.FROM_CHINESE -> Style(
            current.chineseOn,
            current.chineseShowPos,
            current.chineseSingleSense,
            current.chinesePhonetics,
            current.chineseProvider,
            current.chineseTarget
        )

        Direction.FROM_ENGLISH -> Style(
            current.englishOn,
            current.englishShowPos,
            current.englishSingleSense,
            current.englishPhonetics,
            current.englishProvider,
            current.englishTarget
        )
    }

    private fun annotation(query: TranslationQuery, style: Style): CandidateTranslation? {
        val found = if (style.on) find(query, style) else null
        val translation = found?.let { Gloss.display(it.gloss, style.showPos, style.singleSense, it.local) }
        val english = query.direction == Direction.FROM_ENGLISH
        val spoken = when {
            !style.phonetics -> null
            english -> query.word
            style.target == "en" -> found?.let { Gloss.phoneticWords(it.gloss) }
            else -> null
        }
        val phonetic = spoken?.let(::pronunciation)
        if (translation == null && phonetic == null) return null
        return CandidateTranslation(translation, phonetic, english)
    }

    private fun find(query: TranslationQuery, style: Style): Found? =
        local(query, style.target)?.let { Found(it, true) }
            ?: online.cached(Wanted(query, style.provider, style.target))?.let { Found(it, false) }

    private fun local(query: TranslationQuery, target: String): String? {
        val covered = if (query.direction == Direction.FROM_CHINESE) "en" else "zh"
        return if (target == covered) custom.lookup(query.word) ?: builtIn(query) else null
    }

    private fun builtIn(query: TranslationQuery): String? = when (query.direction) {
        Direction.FROM_CHINESE -> chineseGloss.lookup(query.word, 2).joinToString("; ").ifEmpty { null }
        Direction.FROM_ENGLISH -> englishGloss.lookup(query.word, 1).firstOrNull()
    }

    private fun pronunciation(words: String): String? {
        sound(words)?.let { return it }
        return words.split(' ').map { sound(it) ?: return null }.joinToString(" ")
    }

    private fun sound(word: String): String? = phonetics.lookup(word, 1).firstOrNull()

    private companion object {
        const val NO_PROVIDER = "none"
    }
}

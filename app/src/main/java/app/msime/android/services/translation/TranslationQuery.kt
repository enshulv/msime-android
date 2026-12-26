package app.msime.android.services.translation

import app.msime.android.data.SourceUse
import app.msime.android.data.usedAs

enum class Direction { FROM_CHINESE, FROM_ENGLISH }

data class TranslationQuery(val word: String, val direction: Direction)

data class VisibleCandidate(val text: String, val source: String)

fun translationQuery(
    candidate: VisibleCandidate,
    japanese: Boolean,
    simplified: (String) -> String
): TranslationQuery? {
    if (japanese || candidate.source.usedAs(SourceUse.UNTRANSLATED)) return null
    val text = candidate.text
    return when {
        containsHan(text) -> TranslationQuery(simplified(text), Direction.FROM_CHINESE)

        isLatinPhrase(
            text
        ) || candidate.source.usedAs(
            SourceUse.TRANSLATED_BY_ENTRY
        ) -> TranslationQuery(text.lowercase(), Direction.FROM_ENGLISH)

        else -> null
    }
}

internal fun containsHan(text: String): Boolean =
    text.codePoints().anyMatch { Character.UnicodeScript.of(it) == Character.UnicodeScript.HAN }

internal fun isLatinPhrase(text: String): Boolean =
    text.any { it.isAsciiLetter() } && text.all { it.isAsciiLetter() || it == ' ' || it == '-' || it == '\'' }

private fun Char.isAsciiLetter() = this in 'a'..'z' || this in 'A'..'Z'

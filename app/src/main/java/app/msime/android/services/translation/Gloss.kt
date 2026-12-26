package app.msime.android.services.translation

object Gloss {
    private val SEPARATOR = Regex("[;；]")
    private val TAG =
        Regex("^(\\s*)(?:proper n|interj|abbr|prep|conj|pron|art|adj|adv|aux|det|int|num|pl|vt|vi|ad|suf|n|v|a)\\.\\s+")
    private val BRACKETED = Regex("\\([^()]*\\)|（[^（）]*）")
    private const val PHONETIC_WORDS = 3

    fun display(gloss: String, showPos: Boolean, singleSense: Boolean, local: Boolean): String {
        var shown = gloss
        if (singleSense) {
            shown = gloss.split(SEPARATOR).firstOrNull { it.isNotBlank() }.orEmpty().trim()
            if (local) shown = beforeComma(shown)
        }
        if (showPos) return shown
        val separators = SEPARATOR.findAll(shown).map { it.value }.toList()
        return shown.split(SEPARATOR)
            .mapIndexed { index, sense -> untagged(sense) + separators.getOrElse(index) { "" } }
            .joinToString("")
    }

    fun senses(gloss: String): List<String> =
        gloss.split(SEPARATOR).map { untagged(it).trim() }.filter(::saysSomething).distinct()

    fun phoneticWords(gloss: String): String? {
        val first = senses(gloss).firstOrNull() ?: return null
        val head = first.replace(BRACKETED, " ").substringBefore(',').trim().lowercase()
        if (!isLatinPhrase(head)) return null
        val words = head.split(' ').filter { it.isNotEmpty() }
        return if (words.size > PHONETIC_WORDS) null else words.joinToString(" ")
    }

    private fun saysSomething(sense: String): Boolean = sense.replace(BRACKETED, "").isNotBlank()

    private fun untagged(sense: String): String = TAG.replaceFirst(sense, "$1")

    private fun beforeComma(sense: String): String {
        var depth = 0
        for ((index, ch) in sense.withIndex()) {
            when (ch) {
                '(', '（' -> depth++
                ')', '）' -> depth--
                ',' -> if (depth <= 0) return sense.substring(0, index).trim()
            }
        }
        return sense
    }
}

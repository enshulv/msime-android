package app.msime.android.services.ai

class AiContext(private val simplify: (String) -> String) {
    private val committed = StringBuilder()

    fun append(text: String) {
        committed.append(simplify(text))
        if (committed.length > KEPT) {
            var cut = committed.length - KEPT
            if (committed[cut].isLowSurrogate()) cut++
            committed.delete(0, cut)
        }
    }

    fun clear() {
        committed.setLength(0)
    }

    fun text(): String = lastBytes(committed.replace(VISIBLE_RUN) { if (looksSecret(it.value)) "" else it.value })

    private fun looksSecret(run: String): Boolean {
        val letters = run.any { it.isLetter() }
        val digits = run.any { it.isDigit() }
        val symbols = run.any { !it.isLetterOrDigit() }
        return listOf(letters, digits, symbols).count { it } >= 2
    }

    private fun lastBytes(text: String): String {
        var start = text.length
        var bytes = 0
        while (start > 0) {
            val codePoint = text.codePointBefore(start)
            val size = String(Character.toChars(codePoint)).toByteArray().size
            if (bytes + size > LIMIT_BYTES) break
            bytes += size
            start -= Character.charCount(codePoint)
        }
        return text.substring(start)
    }

    private companion object {
        const val LIMIT_BYTES = 1024
        const val KEPT = 4096
        val VISIBLE_RUN = Regex("[\\x21-\\x7E]{8,}")
    }
}

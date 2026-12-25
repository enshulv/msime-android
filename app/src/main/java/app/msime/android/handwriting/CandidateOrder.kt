package app.msime.android.handwriting

private const val MAX_CANDIDATE_BYTES = 4096
internal const val MAX_CANDIDATES = 12

fun orderCandidates(raw: List<String>): List<String> {
    val (han, other) = raw
        .filter { it.isNotEmpty() && it.toByteArray().size <= MAX_CANDIDATE_BYTES }
        .distinct()
        .partition(::containsHan)
    return (han + other).take(MAX_CANDIDATES)
}

private fun containsHan(text: String) =
    text.any { it in '\u3400'..'\u4DBF' || it in '\u4E00'..'\u9FFF' || it in '\uF900'..'\uFAFF' }

package app.msime.android.handwriting

const val ESCAPE = '\u001b'

sealed interface HandwritingKey {
    data object Close : HandwritingKey
    data object CloseAndType : HandwritingKey
    data class Choose(val index: Int) : HandwritingKey
}

fun handwritingKey(key: Char, candidates: Int): HandwritingKey = when {
    key == ESCAPE -> HandwritingKey.Close
    key in '1'..'9' && key - '1' < candidates -> HandwritingKey.Choose(key - '1')
    else -> HandwritingKey.CloseAndType
}

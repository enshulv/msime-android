package app.msime.android.services.voice.local

private const val CHINESE_MARKS = "，。！？：；、（）《》“”‘’「」"
private const val HALF_MARKS = ".?!,"
private const val FULL_MARKS = "。？！，"

private val whitespace = Regex("\\s+")
private val spacesAroundChineseMarks = Regex(" +(?=[$CHINESE_MARKS])|(?<=[$CHINESE_MARKS]) +")
private val sentenceRunIntoCapital = Regex("(?<=[a-z][.?!])(?=[A-Z])")

fun tidyTranscript(raw: String): String {
    val words = raw.trim().split(whitespace)
    val joined = StringBuilder(words.first())
    words.zipWithNext { left, right ->
        if (!joinsWithoutSpace(left, right)) joined.append(' ')
        joined.append(right)
    }
    return widenMarksAfterChinese(joined.toString())
        .replace(spacesAroundChineseMarks, "")
        .replace(sentenceRunIntoCapital, " ")
}

private fun joinsWithoutSpace(left: String, right: String): Boolean {
    val before = left.last()
    val after = right.first()
    val chineseRunsOn = isChinese(before) && (isChinese(after) || after in HALF_MARKS)
    val besideChineseMark = before in CHINESE_MARKS || after in CHINESE_MARKS
    val spelledLetters = endsInLoneCapital(left) && startsWithLoneCapital(right)
    return chineseRunsOn || besideChineseMark || spelledLetters
}

private fun endsInLoneCapital(word: String): Boolean {
    val letters = word.takeLastWhile(::isLatinLetter)
    return letters.length == 1 && letters.first().isUpperCase()
}

private fun startsWithLoneCapital(word: String): Boolean {
    val letters = word.takeWhile(::isLatinLetter)
    return letters.length == 1 && letters.first().isUpperCase()
}

private fun widenMarksAfterChinese(text: String): String {
    val widened = StringBuilder(text)
    for (index in 1 until widened.length) {
        val mark = HALF_MARKS.indexOf(widened[index])
        val insideNumber = widened.getOrNull(index + 1)?.isDigit() == true
        if (mark >= 0 && !insideNumber && isChinese(widened[index - 1])) widened.setCharAt(index, FULL_MARKS[mark])
    }
    return widened.toString()
}

private fun isLatinLetter(char: Char): Boolean = char in 'a'..'z' || char in 'A'..'Z'

private fun isChinese(char: Char): Boolean = when (Character.UnicodeScript.of(char.code)) {
    Character.UnicodeScript.HAN,
    Character.UnicodeScript.HIRAGANA,
    Character.UnicodeScript.KATAKANA -> true

    else -> false
}

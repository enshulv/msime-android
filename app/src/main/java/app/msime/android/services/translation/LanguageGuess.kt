/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.services.translation

private const val VIETNAMESE_ONLY = "ăđơưạảấầẩẫậắằẳẵặẹẻẽếềểễệỉịọỏốồổỗộớờởỡợụủứừửữựỳỵỷỹ"

fun guessLanguage(text: String): String? {
    val scripts = text.codePoints().toArray().map { Character.UnicodeScript.of(it) }.toSet()
    return when {
        Character.UnicodeScript.HIRAGANA in scripts || Character.UnicodeScript.KATAKANA in scripts -> "ja"
        Character.UnicodeScript.HANGUL in scripts -> "ko"
        Character.UnicodeScript.THAI in scripts -> "th"
        Character.UnicodeScript.CYRILLIC in scripts -> "ru"
        Character.UnicodeScript.HAN in scripts -> "zh"
        text.lowercase().any { it in VIETNAMESE_ONLY } -> "vi"
        Character.UnicodeScript.LATIN in scripts -> "en"
        else -> null
    }
}

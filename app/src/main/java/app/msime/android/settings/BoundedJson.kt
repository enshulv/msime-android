/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import org.json.JSONException

const val MAX_JSON_DEPTH = 64
const val MAX_JSON_ELEMENTS = 200_000
const val MAX_OWN_FILE_JSON_ELEMENTS = 2_000_000

private const val LITERAL_ENDS = "{}[]/\\:,=;# \t\u000c\r\n"

fun boundedJson(
    text: String,
    maxElements: Int = MAX_JSON_ELEMENTS,
    maxDepth: Int = MAX_JSON_DEPTH,
    maxContainers: Int = maxElements
): String {
    var depth = 0
    var containers = 0
    var elements = 0
    var at = 0
    while (at < text.length) {
        val char = text[at]
        when {
            char == '"' || char == '\'' -> at = afterString(text, at)

            text.startsWith("//", at) || char == '#' -> at = afterLine(text, at)

            text.startsWith("/*", at) -> at = afterBlockComment(text, at)

            text.startsWith("=>", at) -> at += 2

            char == '{' || char == '[' -> {
                depth++
                containers++
                elements++
                at++
            }

            char == '}' || char == ']' -> {
                depth--
                at++
            }

            char == ',' || char == ';' -> {
                elements++
                at++
            }

            char in LITERAL_ENDS -> at++

            else -> at = afterLiteral(text, at)
        }
        if (depth > maxDepth) throw JSONException("JSON nests deeper than $maxDepth")
        if (elements > maxElements) throw JSONException("JSON holds more than $maxElements elements")
        if (containers > maxContainers) throw JSONException("JSON holds more than $maxContainers containers")
    }
    return text
}

private fun afterString(text: String, open: Int): Int {
    var at = open + 1
    while (at < text.length && text[at] != text[open]) at += if (text[at] == '\\') 2 else 1
    return at + 1
}

private fun afterLine(text: String, from: Int): Int {
    var at = from
    while (at < text.length && text[at] != '\n' && text[at] != '\r') at++
    return at
}

private fun afterBlockComment(text: String, open: Int): Int {
    val close = text.indexOf("*/", open + 2)
    return if (close < 0) text.length else close + 2
}

private fun afterLiteral(text: String, from: Int): Int {
    var at = from
    while (at < text.length && text[at] !in LITERAL_ENDS) at++
    return at
}

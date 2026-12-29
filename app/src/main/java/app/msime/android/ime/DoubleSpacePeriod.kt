/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

private const val DOUBLED = "  "
private const val CONTEXT = 3

class DoubleSpacePeriod(private val editor: EditorGateway, private val now: () -> Long, private val window: Long) {
    private class Space(val cursor: Int?, val at: Long)

    private class Period(val mark: String, val cursor: Int?)

    private var space: Space? = null
    private var period: Period? = null

    fun spaced() {
        period = null
        space = if (followsText()) Space(editor.cursor(), now()) else null
    }

    fun replace(mark: String): Boolean {
        val first = space ?: return false
        forget()
        if (editor.selected().isNotEmpty()) return false
        if (now() - first.at > window || editor.cursor() != first.cursor || !followsText()) return false
        if (!editor.replaceBefore(1, mark)) return false
        period = Period(mark, editor.cursor())
        return true
    }

    fun undo(): Boolean {
        val put = period ?: return false
        forget()
        if (editor.selected().isNotEmpty()) return false
        if (editor.cursor() != put.cursor || editor.textBefore(put.mark.length) != put.mark) return false
        return editor.replaceBefore(put.mark.length, DOUBLED)
    }

    fun forget() {
        space = null
        period = null
    }

    private fun followsText(): Boolean {
        val before = editor.textBefore(CONTEXT) ?: return false
        if (!before.endsWith(' ')) return false
        val head = before.dropLast(1)
        return head.isNotEmpty() && Character.isLetterOrDigit(head.codePointBefore(head.length))
    }
}

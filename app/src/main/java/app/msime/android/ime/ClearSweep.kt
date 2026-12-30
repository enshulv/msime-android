/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

private const val MOST_ROUNDS = 256
private const val RECOVERABLE_BYTES = 200_000

class ClearSweep(private val editor: EditorGateway, taken: EditorGateway.Taken) {
    enum class Progress { MORE, DONE, STUCK, INTERRUPTED }

    private val selected = taken.selected
    private val following = taken.following
    private val pieces = ArrayList<String>()
    private var bytes = utf8Size(selected)
    private var written = editor.writes
    private var cursorBefore: Int? = null
    private var rounds = 0

    init {
        keep(taken.before)
    }

    fun removed(): Cleared.Text? {
        if (bytes == 0 || bytes > RECOVERABLE_BYTES) return null
        return Cleared.Text(pieces.asReversed().joinToString(""), selected, following)
    }

    fun step(): Progress {
        if (editor.writes != written) return Progress.INTERRUPTED
        val left = editor.leftover(following) ?: return Progress.INTERRUPTED
        if (left.isEmpty()) return Progress.DONE
        val cursor = editor.cursor()
        val stayed = cursorBefore?.let { before -> cursor != null && cursor >= before } == true
        if (stayed || rounds++ == MOST_ROUNDS || !editor.deleteLeftover(left.length)) return Progress.STUCK
        cursorBefore = cursor
        written = editor.writes
        keep(left)
        return Progress.MORE
    }

    private fun keep(piece: String) {
        bytes += utf8Size(piece)
        if (bytes <= RECOVERABLE_BYTES) pieces.add(piece) else pieces.clear()
    }

    private fun utf8Size(text: String): Int = text.toByteArray(Charsets.UTF_8).size
}

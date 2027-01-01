/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

private const val AROUND = 64

class AppTranslation(private val app: EditorGateway) {
    private var written = ""
    private var linked = false
    private var place: Pair<String, String>? = null

    fun anchor() {
        place = around()
    }

    fun survives(): Boolean = if (written.isEmpty()) place != null && place == around() else inPlace()

    fun write(text: String) {
        if (text == written) return
        if (!linked && written.isNotEmpty() && inPlace()) {
            app.finishComposing()
            app.deleteBefore(written.length)
        }
        if (text.isNotEmpty()) {
            app.compose(text)
        } else if (linked) {
            app.discardComposing()
        }
        written = text
        linked = text.isNotEmpty()
    }

    fun keep() {
        if (written.isNotEmpty()) app.finishComposing()
        forget()
        anchor()
    }

    fun unlink() {
        if (linked) app.finishComposing()
        linked = false
    }

    fun forget() {
        written = ""
        linked = false
        place = null
    }

    fun leftBehind(start: Int, end: Int, composingEnd: Int): Boolean = when {
        written.isEmpty() -> emptied()

        composingEnd >= 0 -> start != composingEnd || end != composingEnd

        else -> {
            linked = false
            !inPlace()
        }
    }

    private fun emptied(): Boolean {
        val before = place
        anchor()
        return before != null && before != NOTHING && place == NOTHING
    }

    private fun around(): Pair<String, String>? {
        val before = app.styledBefore(AROUND)?.toString() ?: return null
        val after = app.textAfter(AROUND) ?: return null
        return before to after
    }

    private fun inPlace(): Boolean = app.styledBefore(written.length)?.toString() == written

    private companion object {
        val NOTHING = "" to ""
    }
}

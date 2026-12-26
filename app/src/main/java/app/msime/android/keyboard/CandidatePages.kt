/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

private const val DIGITS = 9

class CandidatePages(
    private val total: Int,
    private val unnumbered: Int = 0,
    private val length: (start: Int, page: Int) -> Int
) {
    private val starts = mutableListOf(0)

    fun start(page: Int): Int? {
        if (total == 0) return null
        while (starts.size <= page) {
            val last = starts.last()
            val next = last + length(last, starts.size - 1).coerceAtLeast(1)
            if (next >= total) return null
            starts.add(next)
        }
        return starts[page]
    }

    fun startOf(page: Int): Int = start(page) ?: 0

    fun end(page: Int): Int = start(page + 1) ?: total

    fun pageOf(index: Int): Int {
        var page = 0
        while (true) {
            val next = start(page + 1) ?: return page
            if (next > index) return page
            page++
        }
    }

    val count: Int
        get() = if (total == 0) 0 else pageOf(total) + 1

    fun selected(highlighted: Int): Int? = when {
        total == 0 -> null
        highlighted in 0 until total -> highlighted
        else -> 0
    }

    fun firstNumbered(page: Int): Int = maxOf(startOf(page), unnumbered)

    fun numberOnPage(page: Int, index: Int): Int? {
        val first = firstNumbered(page)
        if (index < first || index >= end(page)) return null
        return (index - first + 1).takeIf { it <= DIGITS }
    }

    fun numberInList(index: Int): Int? = (index - unnumbered + 1).takeIf { it in 1..DIGITS }

    fun indexOnPage(page: Int, number: Int): Int? =
        (firstNumbered(page) + number - 1).takeIf { number >= 1 && it < end(page) }

    companion object {
        fun uniform(total: Int, size: Int, unnumbered: Int = 0) = CandidatePages(total, unnumbered) { _, _ -> size }
    }
}

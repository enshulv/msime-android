/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.community

import java.util.concurrent.Executor

private const val MOST_PAGES_WITHOUT_ANYTHING_NEW = 5

enum class ShelfPhase { LOADING, READY, END, FAILED }

data class ShelfState<T>(
    val works: List<T> = emptyList(),
    val phase: ShelfPhase = ShelfPhase.LOADING,
    val error: CommunityError? = null
)

class CommunityShelf<T : Work>(
    private val fetch: (Search, Int) -> Answer<Page<T>>,
    private val background: Executor,
    private val main: Executor,
    private val changed: (ShelfState<T>) -> Unit
) {
    var state = ShelfState<T>()
        private set
    private var search = Search()
    private var offset = 0
    private var round = 0

    fun search(wanted: Search) {
        round++
        search = wanted
        offset = 0
        publish(ShelfState())
        load(MOST_PAGES_WITHOUT_ANYTHING_NEW)
    }

    fun more() = resume(ShelfPhase.READY)

    fun retry() = resume(ShelfPhase.FAILED)

    fun close() {
        round++
    }

    private fun resume(from: ShelfPhase) {
        if (state.phase != from) return
        publish(state.copy(phase = ShelfPhase.LOADING, error = null))
        load(MOST_PAGES_WITHOUT_ANYTHING_NEW)
    }

    private fun load(tries: Int) {
        val asked = round
        val wanted = search
        val from = offset
        background.execute {
            val answer = fetch(wanted, from)
            main.execute { if (asked == round) take(answer, tries - 1) }
        }
    }

    private fun take(answer: Answer<Page<T>>, tries: Int) {
        val page = when (answer) {
            is Answer.Failed -> return publish(state.copy(phase = ShelfPhase.FAILED, error = answer.error))
            is Answer.Got -> answer.value
        }
        offset += page.received
        val listed = state.works.mapTo(HashSet()) { it.id }
        val fresh = page.works.filter { listed.add(it.id) }
        val works = state.works + fresh
        when {
            !page.hasMore || page.received == 0 -> publish(ShelfState(works, ShelfPhase.END))

            fresh.isEmpty() && tries > 0 -> {
                publish(ShelfState(works, ShelfPhase.LOADING))
                load(tries)
            }

            else -> publish(ShelfState(works, ShelfPhase.READY))
        }
    }

    private fun publish(next: ShelfState<T>) {
        state = next
        changed(next)
    }
}

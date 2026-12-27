package app.msime.android.community

import app.msime.android.skin.SkinDesign
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Test

private fun work(id: Int) =
    SkinWork("%08d-0000-0000-0000-000000000000".format(id), "n$id", "", "a", SkinCategory.OTHER, 0, SkinDesign())

private fun page(ids: IntRange, more: Boolean, received: Int = ids.count()) =
    Answer.Got(Page(ids.map(::work), received, more))

class CommunityShelfTest {
    private val asked = mutableListOf<Pair<Search, Int>>()
    private val answers = mutableListOf<Answer<Page<SkinWork>>>()
    private val queued = ArrayDeque<Runnable>()
    private var told = 0
    private val shelf = CommunityShelf<SkinWork>(
        fetch = { search, offset ->
            asked += search to offset
            answers.removeAt(0)
        },
        background = Executor { queued.add(it) },
        main = Executor { it.run() },
        changed = { told++ }
    )

    private fun run() {
        while (queued.isNotEmpty()) queued.removeFirst().run()
    }

    private fun names() = shelf.state.works.map { it.name }

    @Test
    fun pagesAreAskedByHowManyTheServiceHasSent() {
        answers += page(1..2, more = true, received = 3)
        answers += page(3..4, more = false)
        shelf.search(Search())
        assertEquals(ShelfPhase.LOADING, shelf.state.phase)
        run()
        assertEquals(ShelfPhase.READY, shelf.state.phase)
        shelf.more()
        run()
        assertEquals(listOf(0, 3), asked.map { it.second })
        assertEquals(listOf("n1", "n2", "n3", "n4"), names())
        assertEquals(ShelfPhase.END, shelf.state.phase)
        shelf.more()
        run()
        assertEquals(2, asked.size)
    }

    @Test
    fun aWorkThatMovedToTheNextPageIsListedOnce() {
        answers += page(1..3, more = true)
        answers += page(3..4, more = false)
        shelf.search(Search())
        run()
        shelf.more()
        run()
        assertEquals(listOf("n1", "n2", "n3", "n4"), names())
    }

    @Test
    fun askingForMoreWhileOneIsOnTheWayDoesNothing() {
        answers += page(1..1, more = true)
        shelf.search(Search())
        shelf.more()
        shelf.more()
        run()
        assertEquals(1, asked.size)
    }

    @Test
    fun aNewSearchDropsTheAnswerOfTheOldOne() {
        answers += page(1..1, more = false)
        answers += page(2..2, more = false)
        shelf.search(Search("a"))
        shelf.search(Search("b"))
        run()
        assertEquals(listOf("n2"), names())
        assertEquals("b", asked.last().first.words)
    }

    @Test
    fun retryAfterAFailureAsksForTheSamePageAndKeepsWhatIsShown() {
        answers += page(1..2, more = true)
        answers += Answer.Failed(CommunityError.OFFLINE)
        answers += page(3..3, more = false)
        shelf.search(Search())
        run()
        shelf.more()
        run()
        assertEquals(ShelfPhase.FAILED, shelf.state.phase)
        assertEquals(CommunityError.OFFLINE, shelf.state.error)
        assertEquals(listOf("n1", "n2"), names())
        shelf.more()
        run()
        assertEquals(2, asked.size)
        shelf.retry()
        run()
        assertEquals(listOf(0, 2, 2), asked.map { it.second })
        assertEquals(listOf("n1", "n2", "n3"), names())
        assertEquals(null, shelf.state.error)
    }

    @Test
    fun aPageWithNothingNewGoesStraightToTheNext() {
        answers += Answer.Got(Page(emptyList(), 20, true))
        answers += page(1..1, more = false)
        shelf.search(Search())
        run()
        assertEquals(listOf(0, 20), asked.map { it.second })
        assertEquals(listOf("n1"), names())
    }

    @Test
    fun aServiceThatNeverAdvancesIsNotAskedForever() {
        answers += Answer.Got(Page(emptyList(), 0, true))
        shelf.search(Search())
        run()
        assertEquals(ShelfPhase.END, shelf.state.phase)
        repeat(20) { answers += Answer.Got(Page(emptyList(), 20, true)) }
        asked.clear()
        shelf.search(Search("x"))
        run()
        assertEquals(5, asked.size)
        assertEquals(ShelfPhase.READY, shelf.state.phase)
    }

    @Test
    fun aClosedShelfTellsNobody() {
        answers += page(1..1, more = false)
        shelf.search(Search())
        shelf.close()
        val before = told
        run()
        assertEquals(before, told)
    }
}

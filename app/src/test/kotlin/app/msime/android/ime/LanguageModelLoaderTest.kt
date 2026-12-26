package app.msime.android.ime

import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Test

class LanguageModelLoaderTest {
    private class Model(val name: String) : AutoCloseable {
        var closed = false

        override fun close() {
            closed = true
        }
    }

    private class Queue : Executor {
        private val tasks = ArrayDeque<Runnable>()

        override fun execute(command: Runnable) {
            tasks.addLast(command)
        }

        fun run() {
            while (tasks.isNotEmpty()) tasks.removeFirst().run()
        }
    }

    private val background = Queue()
    private val main = Queue()
    private val opened = mutableListOf<Model>()
    private val attached = mutableListOf<String?>()
    private var path: String? = "a"
    private var openable = true

    private val loader = LanguageModelLoader(
        background,
        main,
        { path },
        { name -> if (openable) Model(name).also(opened::add) else null },
        { model: Model? -> attached.add(model?.name) }
    )

    private fun settle() {
        background.run()
        main.run()
    }

    @Test
    fun theModelIsOpenedInTheBackgroundAndAttachedOnTheMainThread() {
        loader.refresh()
        assertEquals(0, opened.size)
        background.run()
        assertEquals(emptyList<String?>(), attached)
        main.run()
        assertEquals(listOf<String?>("a"), attached)
    }

    @Test
    fun removingTheModelDetachesItAtOnce() {
        loader.refresh()
        settle()
        path = null
        loader.refresh()
        assertEquals(listOf("a", null), attached)
    }

    @Test
    fun aLoadOvertakenByARemovalIsClosedUnused() {
        loader.refresh()
        background.run()
        path = null
        loader.refresh()
        main.run()
        assertEquals(listOf<String?>(null), attached)
        assertEquals(true, opened.single().closed)
    }

    @Test
    fun onlyTheLatestLoadIsAttached() {
        loader.refresh()
        path = "b"
        loader.refresh()
        settle()
        assertEquals(listOf<String?>("b"), attached)
        assertEquals(listOf(true, false), opened.map { it.closed })
    }

    @Test
    fun aModelThatCannotBeOpenedMeansNoModel() {
        openable = false
        loader.refresh()
        settle()
        assertEquals(listOf<String?>(null), attached)
    }

    @Test
    fun nothingIsAttachedAfterClosing() {
        loader.refresh()
        background.run()
        loader.close()
        main.run()
        assertEquals(emptyList<String?>(), attached)
        assertEquals(true, opened.single().closed)
    }
}

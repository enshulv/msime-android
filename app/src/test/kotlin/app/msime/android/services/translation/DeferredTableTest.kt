package app.msime.android.services.translation

import app.msime.android.data.CustomTranslations
import java.io.File
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DeferredTableTest {
    @get:Rule
    val folder = TemporaryFolder()

    private class Queue : Executor {
        private val tasks = ArrayDeque<Runnable>()

        override fun execute(task: Runnable) {
            tasks.addLast(task)
        }

        fun run() {
            while (tasks.isNotEmpty()) tasks.removeFirst().run()
        }
    }

    private val background = Queue()
    private val main = Queue()
    private val read = mutableListOf<String>()
    private val entries = mutableMapOf("你好" to listOf("hello"))
    private var arrivals = 0
    private val table = DeferredTable(
        { word, limit ->
            read.add(word)
            entries[word].orEmpty().take(limit)
        },
        background,
        main
    ) { arrivals++ }

    private fun arrive() {
        background.run()
        main.run()
    }

    @Test
    fun aWordIsUnknownUntilItHasBeenReadInTheBackground() {
        assertNull(table.lookup("你好", 1))
        assertEquals(emptyList<String>(), read)
        arrive()
        assertEquals(listOf("hello"), table.lookup("你好", 1))
        assertEquals(1, arrivals)
    }

    @Test
    fun aWordIsReadOnceHoweverOftenItIsAsked() {
        repeat(3) { table.lookup("你好", 1) }
        arrive()
        repeat(3) { table.lookup("你好", 1) }
        arrive()
        assertEquals(listOf("你好"), read)
    }

    @Test
    fun aWordWithNoEntryIsKnownToHaveNone() {
        table.lookup("拟好", 1)
        arrive()
        assertEquals(emptyList<String>(), table.lookup("拟好", 1))
    }

    @Test
    fun forgettingReadsAgainAndDropsAnswersStillOnTheWay() {
        table.lookup("你好", 1)
        background.run()
        table.forget()
        main.run()
        assertNull(table.lookup("你好", 1))
        arrive()
        assertEquals(listOf("你好", "你好"), read)
    }

    @Test
    fun aTableThatCannotBeOpenedYetIsAskedAgain() {
        var open = false
        val late = DeferredTable({ _, _ -> if (open) listOf("hello") else null }, background, main) {}
        late.lookup("你好", 1)
        arrive()
        open = true
        late.lookup("你好", 1)
        arrive()
        assertEquals(listOf("hello"), late.lookup("你好", 1))
    }

    @Test
    fun aTableThatCannotBeOpenedStillLetsTheWordGoOnline() {
        val harness = OnlineHarness()
        val preferences = TranslationPreferences(chineseOn = true, chineseProvider = "bilibili")
        val missing = DeferredTable({ _, _ -> null }, background, main) {}
        val translator = CandidateTranslator(
            preferences = { preferences },
            custom = CustomTranslations(File(folder.root, "custom_translations.txt")),
            chineseGloss = missing,
            englishGloss = { _, _ -> emptyList() },
            phonetics = { _, _ -> emptyList() },
            online = harness.online,
            simplified = { it },
            japanese = { false }
        )
        val visible = listOf(VisibleCandidate("你好", "quanpin"))
        translator.show(visible)
        arrive()
        translator.show(visible)
        harness.settle()
        assertEquals(listOf("你好"), harness.sent.single().words)
    }

    @Test
    fun aTableThatCannotBeOpenedAnnouncesItselfOnce() {
        var announced = 0
        val missing = DeferredTable({ _, _ -> null }, background, main) { announced++ }
        repeat(3) {
            missing.lookup("你好", 1)
            arrive()
        }
        assertEquals(1, announced)
    }

    @Test
    fun nothingGoesOnlineUntilTheLocalTablesHaveAnswered() {
        val harness = OnlineHarness()
        val preferences = TranslationPreferences(chineseOn = true, chineseProvider = "bilibili")
        val translator = CandidateTranslator(
            preferences = { preferences },
            custom = CustomTranslations(File(folder.root, "custom_translations.txt")),
            chineseGloss = table,
            englishGloss = { _, _ -> emptyList() },
            phonetics = { _, _ -> emptyList() },
            online = harness.online,
            simplified = { it },
            japanese = { false }
        )
        val visible = listOf(VisibleCandidate("你好", "quanpin"), VisibleCandidate("拟好", "quanpin"))
        translator.show(visible)
        harness.settle()
        assertEquals(0, harness.sent.size)
        arrive()
        translator.show(visible)
        harness.settle()
        assertEquals(listOf("拟好"), harness.sent.single().words)
    }
}

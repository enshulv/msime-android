package app.msime.android.data

import android.text.InputType
import app.msime.android.core.MsimeEngine
import app.msime.android.privacy.PrivacyGate
import app.msime.android.services.sync.scratch
import app.msime.android.testing.permit
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PhraseBookTest {
    private val directory = scratch()

    private fun <T> book(action: (PhraseBook) -> T): T {
        val engine = MsimeEngine()
        engine.init("/absent/pinyin.dict", "/absent/english.dict", directory.absolutePath)
        return PhraseBook(engine).use(action)
    }

    @Test
    fun addedPhrasesAreReadBackUnderTheirCodeOnly() {
        book { assertEquals(Tally(2, 0, 0), it.add("cyy", listOf("第一行\n第二行", "好的\\n"))) }
        book { it.add("cyyb", listOf("别的编码")) }
        book { assertEquals(setOf("第一行\n第二行", "好的\\n"), it.texts("cyy")) }
    }

    @Test
    fun addingWhatIsAlreadyThereIsNotAFailure() {
        book { it.add("cyy", listOf("好的")) }
        book {
            assertEquals(Tally(1, 1, 0), it.add("cyy", listOf("好的", "晚安")))
            assertEquals(setOf("好的", "晚安"), it.texts("cyy"))
        }
    }

    @Test
    fun aPhraseTheEngineWillNotTakeIsCountedAsRefused() {
        book { assertEquals(Tally(1, 0, 1), it.add("cyy", listOf("好的", "长".repeat(5000)))) }
    }

    @Test
    fun aKeptPhraseIsReadBackAsItWasCopiedAndKeptOnce() {
        book {
            assertEquals(Kept.ADDED, it.keep(permit, "a\tb\n\\n"))
            assertEquals(Kept.ALREADY, it.keep(permit, "a\tb\n\\n"))
        }
        book { assertEquals(listOf("a\tb\n\\n"), it.list("cyy")) }
    }

    @Test
    fun nothingIsKeptWithoutACurrentPermit() {
        val gate = PrivacyGate()
        val issued = checkNotNull(gate.permit())
        gate.onEditor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, 0)
        book {
            assertEquals(Kept.REFUSED, it.keep(issued, "口令"))
            assertEquals(emptyList<String>(), it.list("cyy"))
        }
    }

    @Test
    fun aRemovedPhraseIsGone() {
        book {
            it.add("cyy", listOf("好的", "晚安"))
            it.remove("cyy", "好的")
            assertEquals(listOf("晚安"), it.list("cyy"))
        }
    }

    @Test
    fun aWriteThatFailsIsNotReportedAsDone() {
        File(directory, "journal.tsv").mkdirs()

        book { assertNull(it.add("cyy", listOf("好的"))) }
    }

    @Test
    fun sharedPhrasesNeverComeBeforeOrPushOutTheUsersOwn() {
        val engine = MsimeEngine()
        engine.init("/absent/pinyin.dict", "/absent/english.dict", directory.absolutePath)
        engine.use {
            val own = DictionaryRepository(it)
            own.save(WordKind.PHRASE, null, "座右铭", "cyy", null)
            own.save(WordKind.PHRASE, null, "很少用的话", "cyy", 1)
            PhraseBook(it).add("cyy", (1..200).map { number -> "A$number" })

            val listed = own.entries(WordKind.PHRASE).page("cyy", 0, 100) as EntryPage.Found

            assertEquals(listOf("座右铭", "很少用的话"), listed.entries.take(2).map { entry -> entry.text })
        }
    }

    @Test
    fun phrasesFromTheOldPhraseListStayInFrontOfSharedOnesThroughAnExportAndImport() {
        val own = "cyy\t旧短语\t-1\ncyy\t补导的旧短语\t-100123\ncyy\t自己设为零\t0\n"
        val first = listOf("自己设为零", "旧短语", "补导的旧短语")
        val engine = MsimeEngine()
        engine.init("/absent/pinyin.dict", "/absent/english.dict", directory.absolutePath)
        val exported = engine.use {
            val phrases = DictionaryRepository(it)
            phrases.import(WordKind.PHRASE, own, false)
            PhraseBook(it).add("cyy", (1..200).map { number -> "A$number" })
            assertEquals(first, listed(phrases).take(first.size))
            phrases.export(WordKind.PHRASE)
        }

        val second = MsimeEngine()
        second.init("/absent/pinyin.dict", "/absent/english.dict", scratch().absolutePath)
        second.use {
            val phrases = DictionaryRepository(it)
            phrases.import(WordKind.PHRASE, exported, false)
            assertEquals(first, listed(phrases).take(first.size))
            assertEquals(exported, phrases.export(WordKind.PHRASE))
        }
    }

    private fun listed(phrases: DictionaryRepository): List<String> =
        (phrases.entries(WordKind.PHRASE).page("cyy", 0, 100) as EntryPage.Found).entries.map { it.text }

    @Test
    fun moreThanOnePageOfPhrasesIsRead() {
        val many = (1..450).map { "短语$it" }
        book { it.add("cyy", many) }
        book { assertEquals(many.toSet(), it.texts("cyy")) }
    }
}

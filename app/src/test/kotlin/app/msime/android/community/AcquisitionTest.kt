package app.msime.android.community

import app.msime.android.data.Tally
import app.msime.android.skin.SkinDesign
import app.msime.android.skin.SkinLibrary
import java.io.IOException
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private class FakePhrases(vararg start: String) : PhraseStore {
    val held = start.toMutableList()
    var broken = false

    override fun texts(): Set<String> = held.toSet()

    override fun add(texts: List<String>): Tally? {
        if (broken) return null
        held += texts
        return Tally(texts.size, 0, 0)
    }
}

private class FakeDictionaries : DictionaryStore {
    val held = HashMap<String, Long>()
    var answer: DictionaryInstall = DictionaryInstall.Installed(Tally(1, 0, 0))

    override fun revisions(): Map<String, Long> = held.toMap()

    override fun install(work: ResourceWork): DictionaryInstall {
        if (answer is DictionaryInstall.Installed) held[work.id] = work.revision
        return answer
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AcquisitionTest {
    private val skins = SkinLibrary(Files.createTempDirectory("skins").toFile())
    private val phrases = FakePhrases()
    private val dictionaries = FakeDictionaries()

    private fun skin(id: String = WORK, name: String = "竹影") =
        SkinWork(id, name, "", "a", SkinCategory.OTHER, 0, SkinDesign())

    private fun phraseWork(vararg texts: String) =
        ResourceWork(WORK, "问候", "", "a", 1, ResourceContent.Phrases(texts.toList()))

    private fun acquisition(fake: CommunityFake) = Acquisition(fake.api, skins, phrases, dictionaries)

    private fun serving(status: Int, body: String = "") = CommunityFake(
        AccountServer { it.respond(status, body) }::answer
    )

    private fun held() = Held.of(skins, phrases, dictionaries)

    @Test
    fun anObtainedSkinIsInTheLibraryUnderTheWorksIdAndName() {
        serving(200, """{"design":{"background":9}}""").use {
            assertEquals(Holding.MISSING, held().of(skin()))
            assertEquals(Outcome.Done, acquisition(it).skin(skin()))
            val entry = skins.list().single()
            assertEquals(WORK to "竹影", entry.id to entry.name)
            assertEquals(SkinDesign(background = 9), skins.design(WORK))
            assertEquals(Holding.HELD, held().of(skin()))
            assertEquals(Holding.HELD, held().of(skin(id = WORK.uppercase())))
        }
    }

    @Test
    fun aSkinThatCannotBeFetchedLeavesTheLibraryAlone() {
        serving(404).use {
            assertEquals(Outcome.Failed(CommunityError.GONE), acquisition(it).skin(skin()))
            assertTrue(skins.list().isEmpty())
        }
    }

    @Test
    fun aFullLibraryIsSaidSo() {
        repeat(app.msime.android.skin.MAX_SKINS) { skins.save("s$it", SkinDesign()) }
        serving(200, """{"design":{}}""").use {
            assertEquals(Outcome.Full, acquisition(it).skin(skin()))
            assertEquals(Holding.MISSING, held().of(skin()))
        }
    }

    @Test
    fun phrasesNotYetThereAreAdded() {
        phrases.held += "早"
        serving(500).use {
            val work = phraseWork("早", "晚安")
            assertEquals(Holding.MISSING, held().of(work))
            assertEquals(Outcome.Taken(Tally(1, 1, 0)), acquisition(it).phrases(work))
            assertEquals(listOf("早", "晚安"), phrases.held)
            assertEquals(Holding.HELD, held().of(work))
            assertEquals("phrases travel with the listing", 0, it.server.connections.get())
        }
    }

    @Test
    fun phrasesThatCannotBeWrittenAreSaidSo() {
        phrases.broken = true
        serving(500).use { assertEquals(Outcome.Storage, acquisition(it).phrases(phraseWork("早"))) }
    }

    private fun words(revision: Long) = ResourceWork(
        WORK,
        "编程词",
        "",
        "a",
        revision,
        ResourceContent.Words(listOf(SharedWord("pinyin", "yue'zhan", "玥栈", 1)))
    )

    @Test
    fun aDictionaryIsHeldAtItsRevision() {
        serving(500).use {
            assertEquals(Holding.MISSING, held().of(words(1)))
            assertEquals(Outcome.Taken(Tally(1, 0, 0)), acquisition(it).dictionary(words(1)))
            assertEquals(Holding.HELD, held().of(words(1)))
            assertEquals(Holding.OUTDATED, held().of(words(2)))
        }
    }

    @Test
    fun eachWayADictionaryCannotBeInstalledHasItsOwnAnswer() {
        val answers = mapOf(
            DictionaryInstall.Installed(Tally(0, 2, 1)) to Outcome.Taken(Tally(0, 2, 1)),
            DictionaryInstall.NotPinyin to Outcome.NotPinyin,
            DictionaryInstall.Failed to Outcome.Storage
        )
        serving(500).use {
            for ((answer, outcome) in answers) {
                dictionaries.answer = answer
                assertEquals(outcome, acquisition(it).dictionary(words(1)))
            }
        }
    }

    @Test
    fun aStoreThatThrowsIsSaidSo() {
        val failing = object : PhraseStore {
            override fun texts(): Set<String> = throw IOException("no")

            override fun add(texts: List<String>): Tally = throw IOException("no")
        }
        serving(500).use {
            assertEquals(Outcome.Storage, Acquisition(it.api, skins, failing, dictionaries).phrases(phraseWork("早")))
        }
    }
}

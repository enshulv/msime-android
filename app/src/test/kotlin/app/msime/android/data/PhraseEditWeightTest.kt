package app.msime.android.data

import app.msime.android.core.MsimeEngine
import app.msime.android.services.sync.scratch
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val LOWEST = -2147483648L
private const val HIGHEST = 2147483647L

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PhraseEditWeightTest {
    private val directory = scratch()

    private fun <T> words(action: (DictionaryRepository) -> T): T = MsimeEngine().use {
        it.init("/absent/pinyin.dict", "/absent/english.dict", directory.absolutePath)
        action(DictionaryRepository(it))
    }

    private fun DictionaryRepository.phrases(): List<DictionaryEntry> =
        (entries(WordKind.PHRASE).page("", 0, 100) as EntryPage.Found).entries

    private fun DictionaryRepository.resave(text: String, weight: Long?): EntryError =
        save(WordKind.PHRASE, phrases().single(), text, "dz", weight).error

    @Test
    fun aNegativeWeightGivenWithAnEditIsTheWeightThatIsStored() {
        words {
            it.import(WordKind.PHRASE, "dz\t旧地址\t-3", false)

            assertEquals(EntryError.NONE, it.resave("新地址", it.phrases().single().weight))
            assertEquals(-3L, it.phrases().single().weight)

            assertEquals(EntryError.NONE, it.resave("新地址", -30))
            assertEquals(-30L, it.phrases().single().weight)

            assertEquals(EntryError.NONE, it.resave("新地址", -1))
            assertEquals(-1L, it.phrases().single().weight)

            assertEquals(EntryError.NONE, it.resave("新地址", null))
            assertEquals(10L, it.phrases().single().weight)
        }
    }

    @Test
    fun aPhraseWeightOutsideThirtyTwoBitsIsRefusedAndTheOldOneKept() {
        words {
            assertEquals(EntryError.NONE, it.save(WordKind.PHRASE, null, "地址", "dz", HIGHEST).error)
            assertEquals(EntryError.NONE, it.resave("地址", LOWEST))

            assertEquals(EntryError.WEIGHT_TOO_LARGE, it.resave("地址", HIGHEST + 1))
            assertEquals(EntryError.WEIGHT_TOO_LARGE, it.resave("地址", LOWEST - 1))

            assertEquals(LOWEST, it.phrases().single().weight)
        }
    }

    @Test
    fun aWordWeightOutsideThirtyTwoBitsIsRefused() {
        words {
            val result = it.save(WordKind.ENGLISH, null, "Zyzzyva", "zyzzyva", HIGHEST + 1)

            assertEquals(EntryError.WEIGHT_TOO_LARGE, result.error)
            assertEquals("", it.export(WordKind.ENGLISH))
        }
    }
}

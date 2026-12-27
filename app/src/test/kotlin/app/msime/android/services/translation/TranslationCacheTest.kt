package app.msime.android.services.translation

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TranslationCacheTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { File(folder.root, "cache.tsv") }

    private fun key(
        word: String,
        target: String = "en",
        identity: String = "a",
        direction: Direction = Direction.FROM_CHINESE
    ) = TranslationKey(identity, target, direction, word)

    @Test
    fun entriesAreSeparatedByEveryPartOfTheKey() {
        val cache = TranslationCache(null)
        cache.put(key("你好"), "hello")
        assertEquals("hello", cache.get(key("你好")))
        assertNull(cache.get(key("你好", target = "fr")))
        assertNull(cache.get(key("你好", identity = "b")))
        assertNull(cache.get(key("你好", direction = Direction.FROM_ENGLISH)))
    }

    @Test
    fun shortEnglishAndChineseResultsSurviveARestart() {
        val first = TranslationCache(file)
        first.put(key("你好"), "hello")
        first.put(key("apple", "zh", direction = Direction.FROM_ENGLISH), "苹果")
        first.put(key("再见", "fr"), "au revoir")
        first.put(key("长"), "x".repeat(33))
        first.put(key("边"), "y".repeat(32))
        first.put(key("OK"), "ok")
        val second = TranslationCache(file)
        assertEquals("hello", second.get(key("你好")))
        assertEquals("苹果", second.get(key("apple", "zh", direction = Direction.FROM_ENGLISH)))
        assertEquals("y".repeat(32), second.get(key("边")))
        assertNull(second.get(key("再见", "fr")))
        assertNull(second.get(key("长")))
        assertNull(second.get(key("OK")))
    }

    @Test
    fun aFullMemoryCacheIsClearedButStoredResultsStay() {
        val cache = TranslationCache(file, capacity = 3)
        cache.put(key("一", "fr"), "un")
        cache.put(key("二", "fr"), "deux")
        cache.put(key("三", "fr"), "trois")
        cache.put(key("四", "fr"), "quatre")
        assertNull(cache.get(key("一", "fr")))
        assertEquals("quatre", cache.get(key("四", "fr")))
        cache.put(key("你好"), "hello")
        cache.put(key("五", "fr"), "cinq")
        cache.put(key("六", "fr"), "six")
        cache.put(key("七", "fr"), "sept")
        assertEquals("hello", cache.get(key("你好")))
    }

    @Test
    fun theStoredFileStaysWithinTheSameLimit() {
        val cache = TranslationCache(file, capacity = 3)
        for (index in 1..10) cache.put(key("词$index"), "w$index")
        assertTrue(file.readLines().size <= 3)
        assertEquals("w10", TranslationCache(file, capacity = 3).get(key("词10")))
    }

    @Test
    fun damagedLinesAreIgnored() {
        file.writeText("garbage\na\ten\tX\t你好\thello\na\ten\tC\t好\tgood\n")
        val cache = TranslationCache(file)
        assertEquals("good", cache.get(key("好")))
        assertNull(cache.get(key("你好")))
    }
}

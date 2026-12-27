package app.msime.android.community

import app.msime.android.core.AssetInstaller
import app.msime.android.data.SeedRepository
import app.msime.android.data.Tally
import app.msime.android.data.backup.mainEngineThread
import app.msime.android.data.openSeedRepository
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val DICTIONARY = "11111111-2222-3333-4444-555555555555"
private const val READ_AHEAD_STEPS = 500
private const val READ_AHEAD_STEP_MILLIS = 10L

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SharedDictionariesTest {
    private val dictionaries = SharedDictionaries(::open, mainEngineThread)

    private fun installed(count: Int) = DictionaryInstall.Installed(Tally(count, 0, 0))

    private fun open(): SeedRepository = openSeedRepository(RuntimeEnvironment.getApplication())

    private fun work(
        revision: Long,
        vararg words: Pair<String, String>,
        name: String = "编程词",
        kind: String = "pinyin"
    ) = ResourceWork(
        DICTIONARY,
        name,
        "",
        "a",
        revision,
        ResourceContent.Words(words.map { SharedWord(kind, it.first, it.second, 5) })
    )

    private fun words(): Set<String> = open().use { repository ->
        repository.sources().flatMap { source ->
            val page = repository.entries(source).page("", 0, 50) as app.msime.android.data.EntryPage.Found
            page.entries.map { "${it.key} ${it.text}" }
        }.toSet()
    }

    @Test
    fun anInstalledDictionaryIsANamedSourceThatRemembersItsRevision() {
        assertEquals(emptyMap<String, Long>(), dictionaries.revisions())
        assertEquals(installed(2), dictionaries.install(work(3, "SHUI'SHAN'TA" to "水杉塔", "yue'zhan" to "玥栈")))
        assertEquals(mapOf(DICTIONARY to 3L), dictionaries.revisions())
        assertEquals(listOf("编程词"), open().use { it.sources().map { source -> source.name } })
        assertEquals(setOf("shui'shan'ta 水杉塔", "yue'zhan 玥栈"), words())
    }

    @Test
    fun installingANewRevisionReplacesTheOldOneAndStaysSwitchedOff() {
        dictionaries.install(work(1, "shui'shan'ta" to "水杉塔", "yue'zhan" to "玥栈"))
        open().use { it.switch(it.sources().single().id, false) }
        val update = work(2, "yue'zhan" to "玥栈", "ji'heng'zhan" to "霁桁栈")
        assertEquals(installed(2), dictionaries.install(update))
        assertEquals(mapOf(DICTIONARY to 2L), dictionaries.revisions())
        assertEquals(setOf("yue'zhan 玥栈", "ji'heng'zhan 霁桁栈"), words())
        assertEquals(listOf(false), open().use { it.sources().map { source -> source.on } })
    }

    @Test
    fun aNameTheUserGaveStaysThroughAnUpdate() {
        dictionaries.install(work(1, "yue'zhan" to "玥栈"))
        open().use { it.rename(it.sources().single().id, "我起的名字") }

        dictionaries.install(work(2, "ji'heng'zhan" to "霁桁栈", name = "编程词新版"))

        assertEquals(listOf("我起的名字"), open().use { it.sources().map { source -> source.name } })
        assertEquals(mapOf(DICTIONARY to 2L), dictionaries.revisions())
    }

    @Test
    fun aDictionaryThatCannotBeWrittenIsNotReportedAsInstalled() {
        File(AssetInstaller.userDataDir(RuntimeEnvironment.getApplication()), "journal.tsv").mkdirs()

        assertEquals(DictionaryInstall.Failed, dictionaries.install(work(1, "yue'zhan" to "玥栈")))
    }

    private fun switchedOffSource() {
        dictionaries.install(work(1, "yue'zhan" to "玥栈"))
        open().use { it.switch(it.sources().single().id, false) }
    }

    @Test
    fun askingWhichAreHeldDoesNotLoadASwitchedOffDictionary() {
        switchedOffSource()

        open().use { keyboard ->
            assertEquals(false, keyboard.listed().single().read)

            assertEquals(mapOf(DICTIONARY to 1L), dictionaries.revisions())
            Thread.sleep(READ_AHEAD_STEPS * READ_AHEAD_STEP_MILLIS / 5)

            val listed = keyboard.sources().single()
            assertEquals(false, listed.read)
            assertEquals(false, listed.on)
            assertEquals("编程词", listed.name)
        }
    }

    @Test
    fun askingWhichAreHeldLeavesWhatTheDictionaryPageReadAhead() {
        switchedOffSource()
        open().use { page ->
            repeat(READ_AHEAD_STEPS) { if (!page.sources().single().read) Thread.sleep(READ_AHEAD_STEP_MILLIS) }
            assertEquals(1, page.sources().single().count)

            dictionaries.revisions()

            assertEquals(1, page.listed().single().count)
        }
    }

    @Test
    fun aDeletedSourceIsNoLongerHeldAndCanBeInstalledAgain() {
        dictionaries.install(work(1, "yue'zhan" to "玥栈"))
        open().use { it.delete(it.sources().single().id) }
        assertEquals(emptyMap<String, Long>(), dictionaries.revisions())
        assertEquals(installed(1), dictionaries.install(work(1, "yue'zhan" to "玥栈")))
        assertEquals(mapOf(DICTIONARY to 1L), dictionaries.revisions())
    }

    @Test
    fun onlyPinyinWordsCanBeInstalled() {
        assertEquals(DictionaryInstall.NotPinyin, dictionaries.install(work(1, "aaaa" to "工", kind = "wubi")))
        assertEquals(emptyMap<String, Long>(), dictionaries.revisions())
    }

    @Test
    fun aWordThatReadsAsAFileMarkDoesNotTakeTheOthersWithIt() {
        assertEquals(
            DictionaryInstall.Installed(Tally(1, 0, 2)),
            dictionaries.install(work(1, "a" to "---", "a" to "#", "yue'zhan" to "玥栈"))
        )
        assertEquals(setOf("yue'zhan 玥栈"), words())
    }

    @Test
    fun aWordListWithNothingToTakeSaysSo() {
        val known = work(1, "dai'ma" to "代码")
        assertEquals(DictionaryInstall.Installed(Tally(0, 1, 0)), dictionaries.install(known))
        assertTrue(dictionaries.revisions().isEmpty())
    }
}

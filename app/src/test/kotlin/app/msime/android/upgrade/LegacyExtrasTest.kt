package app.msime.android.upgrade

import android.content.Context
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.data.AppModeRepository
import app.msime.android.settings.RecentItems
import app.msime.android.settings.releasedPreferences
import app.msime.android.testing.permit
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LegacyExtrasTest {
    private val old = LegacyFixture()
    private val context: Context = RuntimeEnvironment.getApplication()
    private val history = ClipboardHistory(context)
    private val recents = RecentItems(context)
    private val modes = AppModeRepository(File(old.root, "app-modes"))

    @Before
    fun setUp() = history.clear()

    @After
    fun tearDown() = old.delete()

    private fun clipboard(content: String) {
        val file = File(old.files, "MSIME/clipboard_history.json")
        file.parentFile?.mkdirs()
        file.writeText(content)
    }

    private fun run(preferences: String = """{"clipboard_history":true}""") {
        old.preferences(preferences)
        old.run()
    }

    @Test
    fun entriesKeepTheirTimeAndPinAndWhatIsAlreadyThereWins() {
        history.add(permit, "已有")
        clipboard(
            """[{"text":"新","timestampMs":2000,"pinned":false},{"text":"置顶","timestampMs":1000,"pinned":true},
            {"text":"已有","timestampMs":9,"pinned":true}]"""
        )

        run()

        assertEquals(listOf("置顶", "已有", "新"), history.entries())
        assertEquals(listOf(true, false, false), history.entryList().map { it.pinned })
        assertEquals(1000L, history.entryList().first().timestampMs)
    }

    @Test
    fun theEarlierPlainArrayKeepsItsOrder() {
        clipboard("""["b","a"]""")

        run()

        assertEquals(listOf("b", "a"), history.entries())
        assertEquals(listOf(2L, 1L), history.entryList().map { it.timestampMs })
    }

    @Test
    fun theOldLimitIsSetBeforeEntriesArrive() {
        clipboard((1..80).joinToString(",", "[", "]") { "\"第$it\"" })

        run("""{"clipboard_history":true,"clipboard_history_limit":100}""")

        assertEquals(100, old.settings.all["clipboard_limit"])
        history.setLimit(100)
        assertEquals(80, history.entries().size)
    }

    @Test
    fun aSwitchedOffHistoryStaysEmptyAndTheFileStays() {
        clipboard("""["秘密"]""")

        run("""{"clipboard_history":false}""")

        assertEquals(emptyList<String>(), history.entries())
        assertEquals("""["秘密"]""", File(old.files, "MSIME/clipboard_history.json").readText())
    }

    @Test
    fun recentEmojiAndSymbolsFollowWhatIsAlreadyUsed() {
        context.getSharedPreferences("android-emoji-recents", Context.MODE_PRIVATE).edit()
            .putString("items", """["😀","👍"]""").commit()
        context.getSharedPreferences("android-symbol-recents", Context.MODE_PRIVATE).edit()
            .putString("items", """["※"]""").commit()
        recents.add(permit, "emoji", "👍")
        old.preferences("""{}""")

        old.upgrade().importUsage(releasedPreferences(context), recents, modes)

        assertEquals(listOf("👍", "😀"), recents.list("emoji"))
        assertEquals(listOf("※"), recents.list("symbol"))
    }

    @Test
    fun rememberedLanguagesPerAppAreBroughtOverWithoutReplacingNewOnes() {
        context.getSharedPreferences("android-input-modes", Context.MODE_PRIVATE).edit()
            .putBoolean("app:com.example.a", true).putBoolean("app:com.example.b", true)
            .putBoolean("global", true).commit()
        modes.remember(permit, "com.example.b", false)
        old.preferences("""{}""")

        old.upgrade().importUsage(releasedPreferences(context), recents, modes)

        assertEquals(true, modes.english("com.example.a"))
        assertEquals(false, modes.english("com.example.b"))
    }

    @Test
    fun customTranslationsAreCopiedOnce() {
        old.write("user/custom_translations.txt", "水杉\tmetasequoia\n")

        run()

        assertEquals("水杉\tmetasequoia\n", File(old.files, "custom_translations.txt").readText())
    }

    @Test
    fun pendingWordsNotYetInTheJournalAreRead() {
        old.journal { operation("pinyin", "a", "啊", operation = "delete", weight = 0, updatedAt = 50) }
        old.write(
            "PersonalDictionary/sync.json",
            """{"version":1,"requests":[
            {"id":"1","previous":null,"replacement":{"kind":"pinyin","key":"ni'hao","value":"泥嚎","weight":10},"status":"pending"},
            {"id":"2","previous":{"kind":"quickPhrase","key":"dz","value":"旧","weight":10},"status":"pending"},
            {"id":"3","replacement":{"kind":"pinyin","key":"yi","value":"已应用","weight":10},"status":"applied"},
            {"id":"4","previous":{"kind":"pinyin","key":"gai","value":"改前","weight":1},
             "replacement":{"kind":"pinyin","key":"gai","value":"改后","weight":1},"status":"pending"}]}"""
        )
        old.write(
            "DictionaryCollections/outbox.json",
            """{"operations":[{"op":"add","word":{"kind":"english","key":"msime","value":"Msime","weight":1}},
            {"op":"remove","word":{"kind":"wubi98","key":"ggtt","value":"五","weight":1}}]}"""
        )
        val target = RecordingTarget()

        old.run(target)

        assertEquals(
            setOf(
                "delete\tpinyin\ta\t啊\t50",
                "entry\tpinyin\tni'hao\t泥嚎\t10000000000\t0\tadded\t51",
                "phrase-remove\tdz\t旧\t51",
                "delete\tpinyin\tgai\t改前\t51",
                "entry\tpinyin\tgai\t改后\t10000000000\t0\tadded\t51",
                "entry\tenglish\tmsime\tMsime\t10000000000\t0\tadded\t51",
                "delete\twubi98\tggtt\t五\t51"
            ),
            target.records().toSet()
        )
    }

    @Test
    fun aLongEntryArrivesWholeAndAnOverlongOneIsListedInsteadOfCut() {
        clipboard("""["${"长".repeat(5000)}","${"超".repeat(10001)}"]""")

        run()

        assertEquals(listOf(5000), ClipboardHistory(RuntimeEnvironment.getApplication()).entries().map { it.length })
        assertTrue("clipboard_skipped:1" in old.upgrade().unsupported())
    }

    @Test
    fun historyIsHeldBackWhenTheOldSwitchCannotBeReadAndBroughtOverOnRequest() {
        clipboard("""["b","a"]""")
        old.write("preferences.json", "{")

        val upgrade = old.run()

        assertEquals(emptyList<String>(), history.entries())
        assertTrue("clipboard_withheld:2" in upgrade.unsupported())
        upgrade.bringClipboard()
        assertEquals(listOf("b", "a"), history.entries())
        assertTrue(upgrade.unsupported().none { it.startsWith("clipboard_withheld") })
    }

    @Test
    fun historyLeftBecauseItsSwitchWasOffIsStillListed() {
        clipboard("""["b","a"]""")

        run("""{"clipboard_history":false}""")

        assertTrue("clipboard_off:2" in old.upgrade().unsupported())
    }
}

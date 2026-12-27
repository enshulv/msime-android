package app.msime.android.upgrade

import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LegacyGoldenTest {
    private val old = LegacyFixture()

    @After
    fun tearDown() = old.delete()

    @Test
    fun whatIsHandedToTheEngineIsExactlyWhatTheEngineTestReads() {
        val words = listOf("公式", "公示", "工时").map { "gong'shi" to it }
        old.lexicon(tables = mapOf("tbl_2_g" to words))
        old.journal {
            operation("pinyin", "gong'shi", "公示")
            operation("pinyin", "ni'hao", "泥蒿", operation = "delete", weight = 0)
            operation("wubi", "ggtt", "自造", userInserted = 1)
            operation("english", "msime", "Msime", userInserted = 1)
            operation("quick", "dz", "示例路 2 号", weight = 10)
            execSQL(
                "CREATE TABLE fixed_candidate_positions(context_key TEXT,entry_key TEXT,value TEXT,position INTEGER)"
            )
            execSQL("INSERT INTO fixed_candidate_positions VALUES('gong''shi','gong''shi','工时',2)")
        }
        old.write("CommonPhrases.json", """{"phrases":[{"id":"1","text":"收到，\n稍后回复"}]}""")
        val target = RecordingTarget()

        old.run(target)

        assertEquals(listOf(golden("words.tsv")), target.words)
        assertEquals(
            listOf(golden("words.snapshot"), golden("phrases.snapshot"), golden("common.snapshot")),
            target.snapshots
        )
    }

    private fun golden(name: String): String = File("src/test/resources/golden/upgrade", name).readText()
}

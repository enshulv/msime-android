package app.msime.android.upgrade

import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.zip.CRC32
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LegacyWordsTest {
    private val old = LegacyFixture()
    private val target = RecordingTarget()

    @After
    fun tearDown() = old.delete()

    private fun rows(vararg words: String, key: String = "gong'shi") = words.map { key to it }

    private fun gongshi() = old.lexicon(tables = mapOf("tbl_2_g" to rows("公式", "公示", "共识", "攻势", "公事", "工时")))

    @Test
    fun aPickedWordKeepsItsPlaceByPinningEverythingUpToIt() {
        gongshi()
        old.journal { operation("pinyin", "gong'shi", "公示") }

        old.run(target)

        assertEquals(listOf("gong'shi\t公式\t10000001\ngong'shi\t公示\t10000000\n"), target.words)
    }

    private fun switchedOffAndRemoved() {
        old.write(
            "DictionaryCollections/index.json",
            """{"version":1,"collections":[{"id":"1","name":"a","kind":"pinyin","enabled":false}]}"""
        )
        old.write("DictionaryCollections/1.json", """{"entries":[{"key":"ni hao","value":"拟好","weight":1}]}""")
        val words = listOf("ni'hao" to "拟好", "gong'shi" to "公示").joinToString(",") { (key, value) ->
            """{"op":"remove","word":{"kind":"pinyin","key":"$key","value":"$value"}}"""
        }
        old.write("DictionaryCollections/outbox.json", """{"operations":[$words]}""")
        old.journal {
            operation("pinyin", "mei'you", "梅油", userInserted = 1)
            operation("pinyin", "ni'hao", "拟好", operation = "delete", weight = 0)
        }
    }

    private fun removed() = target.records().filter { it.startsWith("delete\t") }.map { it.split('\t')[3] }.toSet()

    @Test
    fun aRemovalThatOnlySwitchingADictionaryOffWroteIsNotBroughtOver() {
        switchedOffAndRemoved()

        old.run(target)

        assertEquals(setOf("公示"), removed())
    }

    @Test
    fun aSwitchedOffDictionaryThatRunsOutOfMemoryDoesNotCostTheUsersWords() {
        switchedOffAndRemoved()
        old.readDictionary = { _, _ -> throw OutOfMemoryError() }

        val upgrade = old.run(target)

        assertTrue(target.records().any { it.startsWith("entry\tpinyin\tmei'you\t梅油") })
        assertEquals(setOf("拟好", "公示"), removed())
        assertEquals(emptySet<Category>(), upgrade.failures().keys)
    }

    @Test
    fun deletedWordsLeaveTheOrderAndStayDeleted() {
        gongshi()
        old.journal {
            operation("pinyin", "gong'shi", "共识")
            operation("pinyin", "gong'shi", "公示", operation = "delete", weight = 0, updatedAt = 1_760_000_123)
        }

        old.run(target)

        assertEquals(listOf("gong'shi\t公式\t10000001\ngong'shi\t共识\t10000000\n"), target.words)
        assertEquals(listOf("delete\tpinyin\tgong'shi\t公示\t1760000123"), target.records())
    }

    @Test
    fun addedWordsBeyondTheFirstTwentyAndWubiAddedWordsGoIntoTheSnapshot() {
        val many = (1..20).map { "词$it" } + "靠后"
        old.lexicon(tables = mapOf("tbl_1_a" to rows(*many.toTypedArray(), key = "a")))
        old.journal {
            operation("pinyin", "a", "靠后", userInserted = 1)
            operation("wubi98", "ggtt", "自造", userInserted = 1)
            operation("english", "msime", "Msime", userInserted = 1)
        }

        old.run(target)

        assertEquals(emptyList<String>(), target.words)
        assertEquals(
            setOf(
                "entry\tpinyin\ta\t靠后\t10000000000\t0\tadded\t0",
                "entry\twubi98\tggtt\t自造\t10000000000\t0\tadded\t0",
                "entry\tenglish\tmsime\tMsime\t10000000000\t0\tadded\t0"
            ),
            target.records().toSet()
        )
    }

    @Test
    fun withoutAWorkingLexiconLearnedWordsKeepTheirRelativeOrder() {
        old.journal {
            operation("pinyin", "shui'shan", "水杉", weight = 5_000, userInserted = 1)
            operation("pinyin", "shui'shan", "水衫", weight = 9_000)
            operation("pinyin", "shui'shan", "残留", weight = 0)
        }

        old.run(target)

        assertEquals(listOf("shui'shan\t水衫\t10000001\nshui'shan\t水杉\t10000000\n"), target.words)
    }

    @Test
    fun learnedWubiWordsAreRankedByTheWubiTable() {
        old.lexicon(tables = mapOf("wubi86" to listOf("ggtt" to "甲", "ggtt" to "乙")))
        old.journal { operation("wubi", "ggtt", "乙") }

        old.run(target)

        assertEquals(listOf("ggtt\t甲\t10000001\nggtt\t乙\t10000000\n"), target.words)
    }

    @Test
    fun fixedPositionsFindTheirDictionary() {
        old.preferences("""{"wubi_profile":"wubi86"}""")
        old.lexicon(tables = mapOf("wubi86" to listOf("ggtt" to "五")))
        old.journal {
            execSQL(
                "CREATE TABLE fixed_candidate_positions(context_key TEXT,entry_key TEXT,value TEXT,position INTEGER)"
            )
            execSQL("INSERT INTO fixed_candidate_positions VALUES('gong''shi','gong''shi','工时',2)")
            execSQL("INSERT INTO fixed_candidate_positions VALUES('ggtt','ggtt','五',1)")
            execSQL("INSERT INTO fixed_candidate_positions VALUES('english:msi','msime','Msime',1)")
        }

        old.run(target)

        assertEquals(
            setOf(
                "fix\tpinyin\tgongshi\tgong'shi\t工时\t2",
                "fix\twubi\tggtt\tggtt\t五\t1",
                "fix\tenglish\tmsi\tmsime\tMsime\t1"
            ),
            target.records().toSet()
        )
    }

    @Test
    fun theStampedTableWinsOverTheOlderPositionTable() {
        old.journal {
            execSQL(
                "CREATE TABLE fixed_candidate_positions(context_key TEXT,entry_key TEXT,value TEXT,position INTEGER)"
            )
            execSQL("INSERT INTO fixed_candidate_positions VALUES('a','a','旧',3)")
            execSQL(
                "CREATE TABLE fixed_candidate_position_state" +
                    "(context_key TEXT,entry_key TEXT,value TEXT,position INTEGER,updated_at INTEGER)"
            )
            execSQL("INSERT INTO fixed_candidate_position_state VALUES('a','a','新',4,1)")
        }

        old.run(target)

        assertEquals(listOf("fix\tpinyin\ta\ta\t新\t4"), target.records())
    }

    @Test
    fun aJournalFromAnEarlyReleaseHasNoUserInsertedColumn() {
        val file = File(old.files, "bootstrap/state/user/msime_user.db")
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL(
                "CREATE TABLE user_dictionary_operations(dictionary TEXT,key TEXT,value TEXT,operation TEXT," +
                    "weight INTEGER,display TEXT,updated_at INTEGER)"
            )
            db.execSQL("INSERT INTO user_dictionary_operations VALUES('pinyin','a','啊','upsert',5,'',1)")
        }

        old.run(target)

        assertEquals(listOf("a\t啊\t10000000\n"), target.words)
    }

    @Test
    fun rowsStillInTheWriteAheadLogAreReadAndTheOldFilesAreNotTouched() {
        val source = old.journal(wal = true) {}
        val writer = SQLiteDatabase.openDatabase(source.path, null, SQLiteDatabase.OPEN_READWRITE)
        writer.enableWriteAheadLogging()
        writer.rawQuery("PRAGMA wal_autocheckpoint=0", null).use { it.moveToFirst() }
        writer.operation("pinyin", "a", "啊")
        val log = File(source.path + "-wal")
        assertTrue(log.length() > 0)
        val before = source.readBytes() to log.readBytes()

        old.run(target)

        assertEquals(listOf("a\t啊\t10000000\n"), target.words)
        assertArrayEquals(before.first, source.readBytes())
        assertArrayEquals(before.second, log.readBytes())
        writer.close()
    }

    @Test
    fun aDamagedJournalFailsOnlyTheWordsAndIsKept() {
        val file = File(old.files, "bootstrap/state/user/msime_user.db")
        file.parentFile?.mkdirs()
        file.writeText("not a database ".repeat(400))
        old.preferences("""{"learning":false}""")

        val upgrade = old.run(target)

        assertEquals(emptyList<String>(), target.words)
        assertTrue(Category.WORDS in upgrade.failures())
        assertEquals(false, old.settings.all["opt_learning"])
        assertTrue(file.exists())
        assertEquals("not a database ".repeat(400), file.readText())
        assertEquals(
            emptyList<String>(),
            File(old.cache, "upgrade").walk().filter {
                it.isFile
            }.map { it.name }.toList()
        )
    }

    @Test
    fun aRefusedImportIsTriedAgainAndAFinishedOneIsNot() {
        old.journal { operation("pinyin", "a", "啊") }
        val refusing = RecordingTarget(succeeds = false)

        assertTrue(Category.WORDS in old.run(refusing).failures())
        val finished = old.run(target)
        old.run(target)

        assertEquals(1, target.words.size)
        assertFalse(Category.WORDS in finished.failures())
    }

    @Test
    fun aRunKilledBeforeTheWordsWereAppliedStartsOver() {
        old.journal { operation("pinyin", "a", "啊") }
        old.upgrade().prepare()

        old.run(target)

        assertEquals(listOf("a\t啊\t10000000\n"), target.words)
    }

    @Test
    fun twoImportsStartedTogetherBringTheWordsOverOnce() {
        old.journal { operation("pinyin", "a", "啊") }
        val first = old.upgrade()
        val second = old.upgrade()
        val start = CountDownLatch(1)
        val prepared = listOf(first, second).map { upgrade ->
            val result = FutureTask {
                start.await()
                upgrade.prepare()
            }
            Thread(result).start()
            result
        }
        start.countDown()
        val (one, other) = prepared.map { it.get(10, TimeUnit.SECONDS) }

        first.apply(one, target)
        second.apply(other, target)

        assertEquals(listOf("a\t啊\t10000000\n"), target.words)
        assertEquals(emptyMap<Category, String>(), old.upgrade().failures())
    }

    @Test
    fun anImportOfAnExportedFileDoesNotDisturbOneInProgress() {
        old.journal { operation("pinyin", "a", "啊") }
        val running = old.upgrade()
        val prepared = running.prepare()

        old.upgrade().importExport("水杉\tshui'shan\t1\n".toByteArray(), RecordingTarget())
        running.apply(prepared, target)

        assertEquals(listOf("a\t啊\t10000000\n"), target.words)
        assertEquals(emptyMap<Category, String>(), running.failures())
    }

    @Test
    fun theSnapshotCarriesItsChecksumsAndItsCount() {
        old.journal {
            operation("quick", "dz", "示例路\t2 号\\甲", weight = 10, updatedAt = 7)
        }

        old.run(target)

        val lines = target.snapshots.single().split('\n')
        assertEquals("", lines.last())
        val body = lines.dropLast(1)
        body.forEach { line ->
            val content = line.substringBeforeLast('\t')
            val crc = CRC32().apply { update(content.toByteArray()) }
            assertEquals("%08x".format(crc.value), line.substringAfterLast('\t'))
        }
        assertEquals("H\tmsime-userdata\t2\tsnapshot\t0", body.first().substringBeforeLast('\t'))
        assertEquals("phrase\tdz\t示例路\\t2 号\\\\甲\t10\t7", body[1].substringBeforeLast('\t'))
        assertEquals("E\t1", body.last().substringBeforeLast('\t'))
    }

    @Test
    fun removedPhrasesStayRemovedAndCommonPhrasesGetOneCode() {
        old.journal { operation("quick", "dz", "示例", operation = "delete", weight = 0, updatedAt = 9) }
        old.write("CommonPhrases.json", """{"phrases":[{"id":"1","text":"收到，\n稍后回复","pack":null}],"packs":[]}""")

        old.run(target)

        assertEquals(
            listOf("phrase-remove\tdz\t示例\t9", "phrase\tcyy\t收到，\\n稍后回复\t10\t0"),
            target.records()
        )
    }

    @Test
    fun unreadableCommonPhrasesDoNotStopTheShortcutPhrases() {
        old.journal { operation("quick", "dz", "示例", weight = 10, updatedAt = 9) }
        old.write("CommonPhrases.json", "{")

        val upgrade = old.run(target)

        assertEquals(listOf("phrase\tdz\t示例\t10\t9"), target.records())
        assertEquals(setOf(Category.COMMON_PHRASES), upgrade.failures().keys)
    }

    @Test
    fun customHelpcodeTablesAreCopiedWithoutReplacingNewOnes() {
        old.write("helpcodes/custom/mine.txt", "state")
        old.write("helpcodes/custom/kept.txt", "old")
        File(old.files, "bootstrap/resources/helpcodes/custom").apply { mkdirs() }.let { resources ->
            File(resources, "mine.txt").writeText("resources")
            File(resources, "other.txt").writeText("other")
        }
        val installed = File(old.files, "helpcode/custom").apply { mkdirs() }
        File(installed, "kept.txt").writeText("new")

        old.run(target)

        assertEquals(
            mapOf("mine.txt" to "state", "other.txt" to "other", "kept.txt" to "new"),
            installed.listFiles().orEmpty().associate { it.name to it.readText() }
        )
    }
}

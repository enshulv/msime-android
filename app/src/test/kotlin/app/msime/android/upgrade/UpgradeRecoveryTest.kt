package app.msime.android.upgrade

import android.content.Context
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import app.msime.android.core.AssetInstaller
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.exportUserData
import app.msime.android.settings.SettingKeys
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private const val STEP_CPU_BUDGET_NANOS = 20_000_000L

@RunWith(RobolectricTestRunner::class)
class UpgradeRecoveryTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val old = LegacyFixture()
    private val backupWords = "泥蒿\tni'hao\t10000\n".toByteArray()

    @After
    fun tearDown() = old.delete()

    private fun oldWord(word: String = "泥嚎", key: String = "ni'hao") =
        old.journal { operation("pinyin", key, word, userInserted = 1) }

    private fun engineSnapshot(): String {
        releasedDataTarget(context)
        val engine = MsimeEngine()
        try {
            val dictionaries = AssetInstaller.dictDir(context)
            assertTrue(
                engine.init(
                    File(dictionaries, "pinyin.msd").absolutePath,
                    File(dictionaries, "english.msd").absolutePath,
                    AssetInstaller.userDataDir(context).absolutePath
                )
            )
            val file = File(context.cacheDir, "exported.snapshot")
            assertTrue(engine.exportUserData(file.absolutePath))
            return file.readText()
        } finally {
            engine.close()
        }
    }

    private fun bringOverThrough(target: UserDataTarget) = target.use { old.run(it) }

    private fun importThrough(target: UserDataTarget) = target.use { old.upgrade().importExport(backupWords, it) }

    @Test
    fun kindsThatNeverGotAChanceDoNotPauseTheKeys() {
        old.preferences("""{"voice_input":{"asr_provider":"openai","asr_token":"key-1234"}}""")
        repeat(3) {
            UpgradeRunner.start(context, old.upgrade(), open = { error("no space") }, spawn = { it.run() })
        }

        val upgrade = old.run()

        assertEquals(null, upgrade.failures()[Category.SECRETS])
    }

    @Test
    fun aBackupImportedBeforeTheMigrationKeepsBothSetsOfWords() {
        oldWord()

        assertEquals(ImportResult.IMPORTED, importThrough(releasedDataTarget(context)))
        bringOverThrough(releasedDataTarget(context))

        val words = engineSnapshot()
        assertTrue("泥蒿" in words)
        assertTrue("泥嚎" in words)
    }

    @Test
    fun aBackupImportedAfterTheMigrationKeepsBothSetsOfWords() {
        oldWord()

        bringOverThrough(releasedDataTarget(context))
        assertEquals(ImportResult.IMPORTED, importThrough(releasedDataTarget(context)))

        val words = engineSnapshot()
        assertTrue("泥蒿" in words)
        assertTrue("泥嚎" in words)
    }

    @Test
    fun learnedWordsDoNotDependOnTheFrequencyListBeingRead() {
        oldWord()
        val target = RecordingTarget()

        old.run(target)

        assertTrue(target.records().any { it.startsWith("entry\tpinyin\tni'hao\t泥嚎\t") })
    }

    @Test
    fun unreadableSettingsDoNotHoldBackWordsOrClipboard() {
        oldWord()
        old.write("preferences.json", "{")
        File(old.files, "MSIME").mkdirs()
        File(old.files, "MSIME/clipboard_history.json").writeText("""[{"text":"剪过的","timestampMs":1}]""")
        val target = RecordingTarget()

        val upgrade = old.run(target)

        assertTrue(target.records().any { "泥嚎" in it })
        assertFalse(Category.WORDS in upgrade.failures())
        assertFalse(Category.CLIPBOARD in upgrade.failures())
    }

    @Test
    fun aDictionaryThatCannotBeOpenedOnlyCostsTheOrder() {
        oldWord()
        File(old.files, "bootstrap/state/user/dictionaries/g1").mkdirs()
        File(old.files, "bootstrap/state/user/dictionaries/g1/msime-pinyin.db").writeText("not a database".repeat(100))
        val target = RecordingTarget()

        val upgrade = old.run(target)

        assertFalse(Category.WORDS in upgrade.failures())
        assertTrue(target.records().any { "泥嚎" in it })
    }

    @Test
    fun wordsThatCannotBeTakenAreCountedInsteadOfSwallowed() {
        old.journal {
            operation("pinyin", "ni'hao", "泥\u0001嚎", userInserted = 1)
            operation("pinyin", "gong'shi", "公示")
        }
        val none = object : UserDataTarget {
            override fun importWords(words: File): Boolean = true

            override fun merge(snapshot: File): Boolean = true

            override fun unplaced(words: File): Int = 1
        }

        old.run(none)

        assertTrue("words_skipped:1" in old.upgrade().unsupported())
        assertTrue("words_unranked:1" in old.upgrade().unsupported())
    }

    @Test
    fun anErrorIsRecordedInsteadOfEndingTheProcess() {
        oldWord()
        val deep = object : UserDataTarget {
            override fun importWords(words: File): Boolean = throw StackOverflowError()

            override fun merge(snapshot: File): Boolean = throw OutOfMemoryError()
        }

        val upgrade = old.run(deep)

        assertTrue(Category.WORDS in upgrade.failures())
    }

    @Test
    fun aKindThatKeepsFailingIsTriedEveryTimeAndCounted() {
        oldWord()
        val refusing = RecordingTarget(succeeds = false)

        old.run(refusing)
        old.run(refusing)
        val third = old.run(refusing)

        assertEquals(3, third.timesFailed(Category.WORDS))
        val later = RecordingTarget()
        val upgrade = old.run(later)
        assertTrue(later.records().any { "泥嚎" in it })
        assertFalse(Category.WORDS in upgrade.failures())
    }

    @Test
    fun switchesClosedByAFailureComeBackWhenTheSettingsAreRead() {
        old.write("preferences.json", "{")
        old.upgrade().importSettings()
        assertEquals(false, old.settings.all["opt_learning"])

        old.preferences("""{"learning":true,"clipboard_history":true}""")
        old.upgrade().importSettings()

        assertEquals(true, old.settings.all["opt_learning"])
        assertEquals(true, old.settings.all[SettingKeys.UtilityClipboardHistory.STORAGE])
    }

    @Test
    fun aSwitchTheUserHadSetStaysWhenTheSettingsAreRead() {
        old.settings.edit().putBoolean("opt_learning", false).commit()
        old.write("preferences.json", "{")
        old.upgrade().importSettings()

        old.preferences("""{"learning":true}""")
        old.upgrade().importSettings()

        assertEquals(false, old.settings.all["opt_learning"])
    }

    @Test
    fun settingsThatDidNotReachTheDiskAreNotCountedAsDone() {
        old.preferences("""{"scheme":"wubi"}""")
        val full = object : SharedPreferences by old.settings {
            override fun edit(): SharedPreferences.Editor {
                val editor = old.settings.edit()
                return object : SharedPreferences.Editor by editor {
                    override fun commit(): Boolean = false
                }
            }
        }
        val upgrade = LegacyUpgrade(
            old.files,
            old.cache,
            full,
            old.state,
            { _, _, _ -> true },
            { app.msime.android.clipboard.ClipboardHistory(context) },
            { app.msime.android.data.statistics.StatisticsStore(context) },
            { emptyMap<String, Any>() },
            1,
            "layout",
            SkinNames("current", " copy"),
            emptySet(),
            SendingRules({ it() }) { true }
        )

        upgrade.importSettings()

        assertTrue(Category.SETTINGS in upgrade.failures())
    }

    @Test
    fun aRollbackJournalIsReadAlongWithItsDatabase() {
        val database = oldWord()
        val journal = File(database.path + "-journal")
        val halfDatabase = File(old.root, "half.db")
        val halfJournal = File(old.root, "half.db-journal")
        SQLiteDatabase.openDatabase(database.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
            db.rawQuery("PRAGMA journal_mode=DELETE", null).use { it.moveToFirst() }
            db.execSQL("PRAGMA cache_size=1")
            db.beginTransaction()
            for (index in 0 until 2_000) db.operation("pinyin", "k$index", "半".repeat(200) + index)
            database.copyTo(halfDatabase)
            journal.copyTo(halfJournal)
            db.endTransaction()
        }
        halfDatabase.copyTo(database, overwrite = true)
        halfJournal.copyTo(journal, overwrite = true)

        val words = readingCopy(database, File(old.cache, "copy")) { copy -> copy.operations().map { it.value } }

        assertEquals(listOf("泥嚎"), words)
        assertEquals(halfDatabase.length(), database.length())
    }

    @Test
    fun manyWordsGoInInSmallPiecesAndOneReadingStaysTogether() {
        old.journal {
            beginTransaction()
            for (index in 0 until 1_500) {
                for (word in listOf("甲", "乙")) operation("pinyin", "k$index", "$word$index", weight = 5)
            }
            setTransactionSuccessful()
            endTransaction()
        }
        val target = RecordingTarget()

        old.run(target)

        assertTrue(target.words.size > 1)
        assertTrue(target.words.all { it.lines().count(String::isNotEmpty) <= 200 })
        val keys = target.words.map { piece ->
            piece.lines().filter(String::isNotEmpty).map { it.substringBefore('\t') }
        }
        assertEquals(1_500, keys.sumOf { it.distinct().size })
    }

    private fun spelled(index: Int): String {
        val syllables = listOf("shi", "gong", "zhong", "hao", "da", "ren", "min", "guo", "jia", "xue")
        return "%05d".format(index).map { syllables[it - '0'] }.joinToString("'")
    }

    @Test
    fun everyFileIsStagedBeforeTheFirstOneIsWritten() {
        oldWord()
        val target = RecordingTarget()
        val upgrade = old.upgrade()
        upgrade.importSettings()
        val prepared = upgrade.prepare()

        upgrade.stage(prepared, target)
        upgrade.apply(prepared, target)

        val staged = target.calls.takeWhile { it.startsWith("stage ") }.map { it.removePrefix("stage ") }
        val written = target.calls.drop(staged.size).map { it.removePrefix("commit ") }
        assertTrue(written.isNotEmpty())
        assertEquals(staged.sorted(), written.sorted())
    }

    @Test
    fun aLargeBackupIsWrittenOverSeveralTurns() {
        val bytes = (0 until 600).joinToString("") { "词$it\t${spelled(it)}\t10000\n" }.toByteArray()
        val target = RecordingTarget()
        val import = old.upgrade().fileImport(bytes)

        import.stage(target)
        assertEquals(emptyList<String>(), target.words + target.snapshots)
        var turns = 0
        while (import.step()) turns++

        import.seal(target)

        assertTrue(turns >= 3)
        assertEquals(ImportResult.IMPORTED, import.result)
    }

    @Test
    fun aWordSpelledUnlikeTheDictionaryCanStillBeTypedAndSeen() {
        oldWord("重庆", "chong'qin")
        releasedDataTarget(context).use { old.run(it) }

        val engine = MsimeEngine()
        try {
            val dictionaries = AssetInstaller.dictDir(context)
            assertTrue(
                engine.init(
                    File(dictionaries, "pinyin.msd").absolutePath,
                    File(dictionaries, "english.msd").absolutePath,
                    AssetInstaller.userDataDir(context).absolutePath
                )
            )
            assertTrue(engine.userWords().any { "chong'qin" in it.toString() && "重庆" in it.toString() })
            "chongqin".forEach { engine.inputLetter(it) }
            assertTrue(engine.candidates().any { it.text == "重庆" })
        } finally {
            engine.close()
        }
    }

    private fun typedCandidates(keys: String): List<String> {
        val engine = MsimeEngine()
        try {
            val dictionaries = AssetInstaller.dictDir(context)
            assertTrue(
                engine.init(
                    File(dictionaries, "pinyin.msd").absolutePath,
                    File(dictionaries, "english.msd").absolutePath,
                    AssetInstaller.userDataDir(context).absolutePath
                )
            )
            keys.forEach { engine.inputLetter(it) }
            return engine.candidates().map { it.text }
        } finally {
            engine.close()
        }
    }

    private fun retriedAfterABackup(word: String, key: String) {
        oldWord(word, key)
        old.run(RecordingTarget(succeeds = false))
        releasedDataTarget(context).use { target ->
            old.upgrade().importExport(backupWords, target)
            old.run(target)
        }
    }

    @Test
    fun aFailedImportIsFinishedAfterABackupWasImportedInBetween() {
        retriedAfterABackup("泥嚎", "ni'hao")

        val words = engineSnapshot()
        assertTrue("泥蒿" in words)
        assertTrue("泥嚎" in words)
        assertFalse(Category.WORDS in old.upgrade().failures())
    }

    @Test
    fun anAddedWordTheNewDictionaryLacksCanBeTypedAfterARetry() {
        releasedDataTarget(context).close()
        assertFalse("泥嚎" in typedCandidates("nihao"))

        retriedAfterABackup("泥嚎", "ni'hao")

        assertTrue("泥嚎" in typedCandidates("nihao"))
        assertTrue("泥嚎" in engineSnapshot())
    }

    private fun userWords(): List<String> {
        val engine = MsimeEngine()
        try {
            val dictionaries = AssetInstaller.dictDir(context)
            assertTrue(
                engine.init(
                    File(dictionaries, "pinyin.msd").absolutePath,
                    File(dictionaries, "english.msd").absolutePath,
                    AssetInstaller.userDataDir(context).absolutePath
                )
            )
            return engine.userWords().map { it.toString() }
        } finally {
            engine.close()
        }
    }

    @Test
    fun aBuiltInWordAddedByHandIsListedAndOneOnlyTypedIsCounted() {
        val word = "水杉".toByteArray().size
        old.journal {
            operation("pinyin", "shui'shan", "水杉", userInserted = 1)
            operation("pinyin", "zhong'guo", "中国", userInserted = 1)
            execSQL("CREATE TABLE personal_dictionary_receipts(request_id TEXT PRIMARY KEY,payload TEXT NOT NULL)")
            execSQL(
                "INSERT INTO personal_dictionary_receipts VALUES(?,?)",
                arrayOf<Any>("0f8fad5b-d9cb-469f-a165-70867728950e", "none;0;10000;9:shui'shan$word:水杉")
            )
        }

        releasedDataTarget(context).use { old.run(it) }

        val listed = userWords()
        assertTrue(listed.any { "水杉" in it })
        assertFalse(listed.any { "中国" in it })
        assertTrue("builtin_words:1" in old.upgrade().notices())
        assertEquals("水杉", typedCandidates("shuishan").first())
    }

    @Test
    fun aWordOfTheUsersOwnCollectionCountsAsAddedByHand() {
        old.write(
            "DictionaryCollections/index.json",
            """{"collections":[{"id":"mine","source":{"type":"user"},"enabled":true}]}"""
        )
        old.write(
            "DictionaryCollections/mine.json",
            """{"entries":[{"kind":"pinyin","key":"shui'shan","value":"水杉","weight":10000}]}"""
        )
        oldWord("水杉", "shui'shan")

        releasedDataTarget(context).use { old.run(it) }

        assertTrue(userWords().any { "水杉" in it })
    }

    @Test
    fun theOldOrderOfAReadingIsTheOrderOnTheNewDictionary() {
        old.lexicon(tables = mapOf("tbl_2_g" to listOf("工时", "公事", "攻势").map { "gong'shi" to it }))
        old.journal { operation("pinyin", "gong'shi", "攻势") }

        releasedDataTarget(context).use { old.run(it) }

        assertEquals(listOf("工时", "公事", "攻势"), typedCandidates("gongshi").take(3))
    }

    private fun costliest(nanos: List<Long>): String = nanos.withIndex().sortedByDescending { it.value }.take(5)
        .joinToString(" ") { "#${it.index}=${it.value / 1_000_000}" }

    private fun threadCpuClock(): () -> Long {
        val bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
        val read = Class.forName("java.lang.management.ThreadMXBean").getMethod("getCurrentThreadCpuTime")
        return { read.invoke(bean) as Long }
    }

    @Test
    fun noStepHoldsTheTypingThreadLongWithLargeWordLists() {
        val cpuNanos = threadCpuClock()
        val report = StringBuilder()
        for (count in listOf(10_000, 50_000)) {
            val fixture = LegacyFixture()
            fixture.journal {
                beginTransaction()
                for (index in 0 until count) {
                    operation("pinyin", spelled(index), "词$index", userInserted = 1, weight = 5)
                }
                setTransactionSuccessful()
                endTransaction()
            }
            val upgrade = fixture.upgrade()
            val started = System.nanoTime()
            val prepared = upgrade.prepare()
            val preparedAt = System.nanoTime()
            var longest = 0L
            var busiest = 0L
            val spentByStep = ArrayList<Long>()
            var slowest = 0
            var steps = 0
            var stagedAt = 0L
            var sealing = 0L
            var closing = 0L
            val kinds = prepared.joinToString { "${it.category}:${it.steps.size}" }
            val opened = releasedDataTarget(context)
            opened.let { target ->
                upgrade.stage(prepared, target)
                stagedAt = System.nanoTime()
                val application = upgrade.application(prepared, target)
                do {
                    application.announce()
                    val from = System.nanoTime()
                    val cpuFrom = cpuNanos()
                    val more = application.step()
                    val spent = cpuNanos() - cpuFrom
                    spentByStep.add(spent)
                    busiest = maxOf(busiest, spent)
                    val took = System.nanoTime() - from
                    val sealedFrom = System.nanoTime()
                    application.seal()
                    sealing = maxOf(sealing, System.nanoTime() - sealedFrom)
                    if (took > longest) slowest = steps
                    longest = maxOf(longest, took)
                    steps++
                } while (more)
                val closedFrom = System.nanoTime()
                target.close()
                closing = System.nanoTime() - closedFrom
            }
            val total = System.nanoTime() - started
            report.appendLine(
                "$count words: prepare ${(preparedAt - started) / 1_000_000} ms, " +
                    "stage ${(stagedAt - preparedAt) / 1_000_000} ms, $steps steps, " +
                    "longest step ${longest / 1_000_000} ms wall (#$slowest of $kinds), " +
                    "${busiest / 1_000_000} ms of typing thread CPU (${costliest(spentByStep)}), " +
                    "off the typing thread longest seal " +
                    "${sealing / 1_000_000} ms and close ${closing / 1_000_000} ms, total ${total / 1_000_000} ms"
            )
            assertFalse(Category.WORDS in upgrade.failures())
            File("build/upgrade-timing.txt").writeText(report.toString())
            assertTrue(report.toString(), busiest in 1..STEP_CPU_BUDGET_NANOS)
            fixture.delete()
        }
    }
}

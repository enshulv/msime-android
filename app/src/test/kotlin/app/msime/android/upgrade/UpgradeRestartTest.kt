package app.msime.android.upgrade

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import app.msime.android.core.AssetInstaller
import app.msime.android.core.MsimeEngine
import app.msime.android.data.AppModeRepository
import app.msime.android.ime.LanguageState
import app.msime.android.ime.MsimeApplication
import app.msime.android.net.NetFeature
import app.msime.android.services.NetworkNotices
import app.msime.android.settings.NetworkConsent
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.upgradeRecords
import app.msime.android.testing.permit
import java.io.File
import java.io.IOException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val LAUNCH_LIMIT_NANOS = 60_000_000_000L

@RunWith(RobolectricTestRunner::class)
class UpgradeRestartTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val old = LegacyFixture(context.filesDir, upgradeRecords(context))
    private val apart = LegacyFixture()

    @Before
    fun setUp() {
        assertFalse("another test left a run unfinished", UpgradeRunner.running)
        upgradeRecords(context).edit().clear().commit()
        AssetInstaller.userDataDir(context).deleteRecursively()
        releasedDataTarget(context).close()
    }

    @After
    fun tearDown() {
        File(context.filesDir, "bootstrap").deleteRecursively()
        old.delete()
        apart.delete()
    }

    @Test
    fun anAgreementDoesNotCoverTheAddressTheUpgradeBringsIn() {
        val consent = NetworkConsent(context)
        val preferences = SettingsStore(context).raw()
        preferences.edit().putString(SettingKeys.VoiceInputAsrProvider.STORAGE, "custom").commit()
        consent.accept(NetFeature.VOICE.name, listOf("custom https://agreed.example.invalid audio"))
        old.preferences(
            """{"voice_input":{"asr_provider":"custom","asr_endpoint":"https://brought.example.invalid/asr"}}"""
        )

        launch()

        assertEquals(
            "https://brought.example.invalid/asr",
            preferences.getString(SettingKeys.VoiceInputAsrEndpoint.STORAGE, null)
        )
        assertFalse(consent.accepted(NetFeature.VOICE.name, "custom https://agreed.example.invalid audio"))
    }

    private fun keptOffVoice() = "kept_off:" + SettingKeys.VoiceInputVoiceInput.STORAGE

    @Test
    fun voiceInputThatStaysOnTheDeviceComesOverAndStillAsksBeforeGoingToACloud() {
        val preferences = SettingsStore(context).raw()
        preferences.edit().clear().commit()
        old.preferences("""{"voice_input":{"enabled":true,"asr_provider":"local"}}""")

        launch()

        assertEquals(true, preferences.all[SettingKeys.VoiceInputVoiceInput.STORAGE])
        assertFalse(keptOffVoice() in upgradeRecords(context).getStringSet("unsupported", null).orEmpty())
        preferences.edit().putString(SettingKeys.VoiceInputAsrProvider.STORAGE, "openai").commit()
        assertTrue(NetworkNotices(context).pending(NetFeature.VOICE))
    }

    @Test
    fun voiceInputIsLeftOffWhenTheServiceAlreadyChosenHereIsACloudOne() {
        val preferences = SettingsStore(context).raw()
        preferences.edit().clear().putString(SettingKeys.VoiceInputAsrProvider.STORAGE, "openai").commit()
        old.preferences("""{"voice_input":{"enabled":true,"asr_provider":"local"}}""")

        launch()

        assertFalse(preferences.contains(SettingKeys.VoiceInputVoiceInput.STORAGE))
        assertTrue(keptOffVoice() in upgradeRecords(context).getStringSet("unsupported", null).orEmpty())
    }

    private fun launch() {
        assertTrue(context is UpgradingApplication)
        (context as Application).onCreate()
        val until = System.nanoTime() + LAUNCH_LIMIT_NANOS
        do {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        } while (UpgradeRunner.running && System.nanoTime() < until)
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun <T> engine(action: (MsimeEngine) -> T): T {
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
            return action(engine)
        } finally {
            engine.close()
        }
    }

    private fun userWords() = engine { it.userWords().map(Any::toString) }

    private fun seen() = "running=${UpgradeRunner.running} words=${userWords()} " +
        "records=${upgradeRecords(context).all}"

    private fun oldWord() = old.journal { operation("pinyin", "ni'hao", "泥嚎", userInserted = 1) }

    @Test
    @Config(application = MsimeApplication::class)
    fun aKindThatFailedOnceIsBroughtOverAtTheNextLaunch() {
        oldWord()
        old.run(RecordingTarget(succeeds = false))

        launch()

        assertTrue(seen(), userWords().any { "泥嚎" in it })
        assertFalse(Category.WORDS in old.upgrade().failures())
    }

    @Test
    @Config(application = MsimeApplication::class)
    fun runsThatWereKilledDoNotStopTheWordsFromArriving() {
        oldWord()
        old.upgrade().prepare()
        old.upgrade().prepare()

        launch()

        assertTrue(seen(), userWords().any { "泥嚎" in it })
    }

    @Test
    fun aKindIsNotDoneBeforeItsDataIsOnDisk() {
        apart.journal { operation("pinyin", "ni'hao", "泥嚎", userInserted = 1) }
        val upgrade = apart.upgrade()
        upgrade.importSettings()
        val application = upgrade.application(upgrade.prepare(), RecordingTarget())

        while (application.step()) Unit

        assertFalse(apart.state.getBoolean("done_WORDS", false))
    }

    private class Watched(private val stored: Boolean = true) : UserDataTarget {
        val persistedOn = ArrayList<Looper?>()
        var closedOn: Looper? = null

        override fun importWords(words: File): Boolean = true

        override fun merge(snapshot: File): Boolean = true

        override fun persist(): Boolean {
            persistedOn.add(Looper.myLooper())
            return stored
        }

        override fun close() {
            closedOn = Looper.myLooper()
        }
    }

    private fun runThrough(build: Long = 1, open: (Context) -> UserDataTarget): LegacyUpgrade {
        val upgrade = apart.upgrade(build)
        UpgradeRunner.start(context, upgrade, open)
        val until = System.nanoTime() + LAUNCH_LIMIT_NANOS
        do {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        } while (UpgradeRunner.running && System.nanoTime() < until)
        return upgrade
    }

    private fun oldSpeechKey() = apart.preferences(
        """{"voice_input":{"enabled":true,"asr_provider":"openai","asr_token":"sk-one"}}"""
    )

    private fun launchWithAKeyStoreThatFails(times: Int) {
        apart.failure = IOException("keystore")
        repeat(times) { runThrough { RecordingTarget() } }
    }

    private fun refill(upgrade: LegacyUpgrade) = upgrade.unsupported().filter { it.startsWith("secret:") }

    @Test
    fun aKeyThatCouldNotBeStoredIsListedAndTakenAtTheNextLaunch() {
        oldSpeechKey()

        launchWithAKeyStoreThatFails(1)

        assertFalse(apart.state.getBoolean("done_SECRETS", false))
        assertEquals(listOf("secret:voice_input.asr_token_openai"), refill(apart.upgrade()))
        apart.failure = null
        val upgrade = runThrough { RecordingTarget() }
        assertEquals(1, apart.saved.size)
        assertTrue(apart.state.getBoolean("done_SECRETS", false))
        assertEquals(emptyList<String>(), refill(upgrade))
    }

    @Test
    fun keysThatFailedThreeLaunchesInARowWaitForTheUser() {
        oldSpeechKey()
        launchWithAKeyStoreThatFails(3)
        apart.failure = null

        val paused = runThrough { RecordingTarget() }

        assertEquals(0, apart.saved.size)
        assertTrue(Category.SECRETS in paused.failures())
        assertEquals(1, refill(paused).size)
        assertTrue(paused.settled())
        paused.retry()
        val upgrade = runThrough { RecordingTarget() }
        assertEquals(1, apart.saved.size)
        assertEquals(emptyList<String>(), refill(upgrade))
    }

    @Test
    fun anUpdatedAppTriesKeysThatWereWaitingForTheUser() {
        oldSpeechKey()
        launchWithAKeyStoreThatFails(3)
        apart.failure = null

        runThrough(build = 2) { RecordingTarget() }

        assertEquals(1, apart.saved.size)
    }

    private fun apartWord() = apart.journal { operation("pinyin", "ni'hao", "泥嚎", userInserted = 1) }

    @Test
    fun aKindWhoseDataCouldNotBeStoredIsNotDoneAndIsTakenAgain() {
        apartWord()

        apart.run(Watched(stored = false))

        assertFalse(apart.state.getBoolean("done_WORDS", false))
        assertTrue(Category.WORDS in apart.upgrade().failures())
        val later = RecordingTarget()
        apart.run(later)
        assertTrue(later.records().any { "泥嚎" in it })
        assertTrue(apart.state.getBoolean("done_WORDS", false))
    }

    @Test
    fun theDataIsStoredAndClosedOffTheTypingThread() {
        apartWord()
        val target = Watched()

        runThrough { target }

        assertTrue(apart.state.getBoolean("done_WORDS", false))
        assertTrue(target.persistedOn.isNotEmpty())
        assertFalse(Looper.getMainLooper() in target.persistedOn)
        assertNotSame(Looper.getMainLooper(), target.closedOn)
    }

    @Test
    fun aRunWhoseThreadCouldNotStartDoesNotStayMarkedAsRunning() {
        apartWord()
        val upgrade = apart.upgrade()

        runCatching { UpgradeRunner.start(context, upgrade, spawn = { throw OutOfMemoryError("thread") }) }

        assertFalse(UpgradeRunner.running)
        assertEquals("OutOfMemoryError", upgrade.failures()[Category.WORDS])
    }

    @Test
    fun aRunWhoseTypingThreadTakesNoMessagesEnds() {
        apartWord()
        val gone = HandlerThread("gone").apply { start() }
        val handler = Handler(gone.looper)
        gone.quit()
        gone.join()
        val upgrade = apart.upgrade()

        UpgradeRunner.start(context, upgrade, typing = handler)
        val until = System.nanoTime() + LAUNCH_LIMIT_NANOS
        while (UpgradeRunner.running && System.nanoTime() < until) Thread.sleep(20)

        assertFalse(UpgradeRunner.running)
        assertTrue(Category.WORDS in upgrade.failures())
    }

    @Test
    fun aDictionaryThatCannotBeOpenedIsReportedAsAFailure() {
        apartWord()

        val upgrade = runThrough { throw IOException("full") }

        assertFalse(UpgradeRunner.running)
        assertEquals("IOException", upgrade.failures()[Category.WORDS])
        assertTrue(upgrade.settled())
        assertEquals(1, upgrade.timesFailed(Category.WORDS))
    }

    @Test
    fun aFileImportThatCannotPrepareTheDictionariesSaysWhy() {
        val opening = apart.upgrade().openImport("泥蒿\tni'hao\t10000\n".toByteArray()) { throw IOException("full") }

        assertEquals("IOException", (opening as Opening.Unavailable).reason)
    }

    private fun manyOldWords() = apart.journal {
        beginTransaction()
        for (index in 0 until 500) operation("pinyin", "k$index", "词$index", weight = 5)
        setTransactionSuccessful()
        endTransaction()
    }

    private fun dieInTheFirstBatch() {
        val upgrade = apart.upgrade()
        val application = upgrade.application(upgrade.prepare(), RecordingTarget())
        application.announce()
        while (File(apart.files, "upgrade-in-flight").readText() != "WORDS:0") {
            assertTrue(application.step())
            application.seal()
            application.announce()
        }
    }

    private fun committed(target: RecordingTarget) = target.calls.filter { it.startsWith("commit ") }

    @Test
    fun aBatchTheAppKeepsDyingInIsSkippedListedAndCanBeTriedAgain() {
        manyOldWords()
        repeat(3) { dieInTheFirstBatch() }
        val target = RecordingTarget()

        val upgrade = apart.run(target)

        assertFalse("commit words0.tsv" in committed(target))
        assertTrue("commit words1.tsv" in committed(target))
        assertTrue(upgrade.unsupported().toString(), "batch_skipped:200" in upgrade.unsupported())
        assertEquals(200, upgrade.skipped())

        upgrade.retry()
        val later = RecordingTarget()
        apart.run(later)
        assertTrue("commit words0.tsv" in committed(later))
        assertEquals(0, apart.upgrade().skipped())
    }

    private class CountedCommits(private val inner: SharedPreferences) : SharedPreferences by inner {
        var commits = 0

        override fun edit(): SharedPreferences.Editor = Counting(inner.edit())

        private inner class Counting(private val editor: SharedPreferences.Editor) :
            SharedPreferences.Editor by editor {
            override fun putString(key: String?, value: String?) = also { editor.putString(key, value) }

            override fun putBoolean(key: String?, value: Boolean) = also { editor.putBoolean(key, value) }

            override fun putInt(key: String?, value: Int) = also { editor.putInt(key, value) }

            override fun putLong(key: String?, value: Long) = also { editor.putLong(key, value) }

            override fun putStringSet(key: String?, values: MutableSet<String>?) =
                also { editor.putStringSet(key, values) }

            override fun remove(key: String?) = also { editor.remove(key) }

            override fun commit(): Boolean {
                commits++
                return editor.commit()
            }
        }
    }

    private fun commitsBringingOver(words: Int): Int {
        val records = context.getSharedPreferences("counted-$words", Context.MODE_PRIVATE)
        val counted = CountedCommits(records)
        val fixture = LegacyFixture(records = counted)
        try {
            fixture.journal {
                beginTransaction()
                for (index in 0 until words) operation("pinyin", "k$index", "词$index", weight = 5)
                setTransactionSuccessful()
                endTransaction()
            }
            val upgrade = fixture.upgrade()
            val prepared = upgrade.prepare()
            val target = RecordingTarget()
            upgrade.stage(prepared, target)
            upgrade.apply(prepared, target)
            assertTrue(counted.commits > 0)
            return counted.commits
        } finally {
            fixture.delete()
        }
    }

    @Test
    fun recordsAreNotSyncedToDiskOnceForEveryBatch() {
        assertEquals(commitsBringingOver(200), commitsBringingOver(2_000))
    }

    @Test
    fun beingKilledTwiceSkipsNothing() {
        manyOldWords()
        repeat(2) { dieInTheFirstBatch() }
        val target = RecordingTarget()

        val upgrade = apart.run(target)

        assertTrue("commit words0.tsv" in committed(target))
        assertEquals(0, upgrade.skipped())
    }

    @Test
    fun anUpdatedAppTriesTheSkippedBatchesAgain() {
        manyOldWords()
        repeat(3) { dieInTheFirstBatch() }
        apart.run()
        assertTrue(apart.state.getBoolean("done_WORDS", false))
        val target = RecordingTarget()

        val upgrade = runThrough(build = 2) { target }

        assertTrue("commit words0.tsv" in committed(target))
        assertEquals(0, upgrade.skipped())
    }

    @Test
    fun anUpdatedAppTriesAPausedKindAgain() {
        apartWord()
        apart.state.edit().putInt("deaths_WORDS:prepare", 3).commit()
        assertEquals("Crashed", apart.run().failures()[Category.WORDS])
        val target = RecordingTarget()

        val upgrade = apart.run(target, build = 2)

        assertTrue(target.records().any { "泥嚎" in it })
        assertFalse(Category.WORDS in upgrade.failures())
    }

    private fun languageAfterUpgrading(scope: String, global: Boolean?, japanese: Boolean = false): Int {
        old.preferences(
            """{"scheme":"${if (japanese) "japanese" else "quanpin"}","ime_mode_scope":"$scope"}"""
        )
        context.getSharedPreferences("android-input-modes", Context.MODE_PRIVATE).edit()
            .clear()
            .apply { if (global != null) putBoolean("global", global) }
            .commit()
        settingsPreferences().edit().clear().commit()

        launch()

        val languages = LanguageState(SettingsStore(context), AppModeRepository.of(context))
        languages.enter(password = false, restarting = false, permit = permit, app = "any.app")
        return languages.mode
    }

    private fun settingsPreferences() = SettingsStore(context).raw()

    @Test
    @Config(application = MsimeApplication::class)
    fun aUserWhoKeptOneLanguageEverywhereInEnglishStaysInEnglish() =
        assertEquals(MsimeEngine.MODE_ENGLISH, languageAfterUpgrading("global", global = true))

    @Test
    @Config(application = MsimeApplication::class)
    fun aJapaneseUserLeftInEnglishEverywhereStaysInEnglish() {
        assertEquals(MsimeEngine.MODE_ENGLISH, languageAfterUpgrading("global", global = true, japanese = true))
        assertTrue(settingsPreferences().getBoolean("language_choice_adopted", false))
    }

    @Test
    @Config(application = MsimeApplication::class)
    fun aUserWhoKeptOneLanguageEverywhereInChineseStaysInChinese() =
        assertEquals(MsimeEngine.MODE_CHINESE, languageAfterUpgrading("global", global = false))

    @Test
    @Config(application = MsimeApplication::class)
    fun theOneLanguageIsNotTakenWhenEachApplicationKeptItsOwn() =
        assertEquals(MsimeEngine.MODE_CHINESE, languageAfterUpgrading("app", global = true))

    @Test
    fun aWordAddedByHandAndTypedBeforeTheDataArrivesIsStillListed() {
        old.journal {
            operation("pinyin", "shui'shan", "水杉", userInserted = 1)
            execSQL("CREATE TABLE personal_dictionary_receipts(request_id TEXT PRIMARY KEY,payload TEXT NOT NULL)")
            execSQL(
                "INSERT INTO personal_dictionary_receipts VALUES(?,?)",
                arrayOf<Any>("0f8fad5b-d9cb-469f-a165-70867728950e", "none;0;10000;9:shui'shan6:水杉")
            )
        }
        engine { engine ->
            "shuishan".forEach { engine.inputLetter(it) }
            val index = engine.candidates().indexOfFirst { it.text == "水杉" }
            assertTrue(index >= 0)
            engine.select(index)
        }
        assertFalse(userWords().any { "水杉" in it })

        releasedDataTarget(context).use { old.run(it) }

        assertTrue(userWords().any { "水杉" in it })
    }

    @Test
    fun wordsCarriedAsTheUsersOwnAreNotCountedAsNotCarried() {
        val words = (1..25).map { "词$it" }
        apart.lexicon(tables = mapOf("tbl_2_g" to words.map { "gong'shi" to it }))
        apart.journal {
            operation("pinyin", "gong'shi", words[21], userInserted = 1)
            operation("pinyin", "gong'shi", words[22])
        }

        apart.run()

        assertTrue(apart.upgrade().unsupported().toString(), "ranked_far:1" in apart.upgrade().unsupported())
    }

    @Test
    fun anEmptyKeyOfOneServiceGroupDoesNotHideTheKeyOfAnother() {
        apart.preferences(
            """{"voice_input":{"asr_provider":"local","asr_tokens":{"elsewhere":"not-a-real-key"}},""" +
                """"ai_assistant":{"tokens":{"elsewhere":""}}}"""
        )

        apart.run()

        assertTrue("service_key:elsewhere" in apart.upgrade().unsupported())
    }

    @Test
    fun theTwoSmallTablesThatStayBehindAreNamed() {
        apart.journal {
            execSQL("CREATE TABLE candidate_selection_state(key TEXT,value TEXT,count INTEGER)")
            execSQL("INSERT INTO candidate_selection_state VALUES('a','b',1)")
            execSQL("CREATE TABLE quick_phrase_slots(slot INTEGER,value TEXT)")
            execSQL("INSERT INTO quick_phrase_slots VALUES(1,'a')")
        }

        apart.run()

        val listed = apart.upgrade().unsupported()
        assertTrue(listed.toString(), "selection_counts:1" in listed)
        assertEquals(listed.toString(), true, "phrase_slots:1" in listed)
    }
}

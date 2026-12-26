package app.msime.android.data

import android.content.pm.ApplicationInfo
import app.msime.android.core.AssetInstaller
import app.msime.android.core.MsimeEngine
import app.msime.android.data.diagnostics.diagnosticLog
import app.msime.android.dictionary.DictionaryActivity
import app.msime.android.services.Backups
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BundledDictionariesTest {
    private val context = RuntimeEnvironment.getApplication()

    private fun MsimeEngine.found(kind: WordKind, query: String): List<String> =
        (DictionaryRepository(this).entries(kind).page(query, 0, PAGE) as EntryPage.Found).entries.map { it.text }

    private fun assertBuiltinWords(engine: MsimeEngine) {
        assertTrue("pinyin", "你好" in engine.found(WordKind.PINYIN, "ni'hao"))
        assertTrue("wubi", "工" in engine.found(WordKind.WUBI86, "aaaa"))
        assertTrue("english", "hello" in engine.found(WordKind.ENGLISH, "hello"))
    }

    @Test
    fun theWordPageFindsTheShippedWords() {
        val page = Robolectric.buildActivity(DictionaryActivity::class.java).setup().get()

        assertBuiltinWords(page.engine)
    }

    @Test
    fun theBackupFindsTheShippedWords() {
        Backups.dictionaryEngine(context).use(::assertBuiltinWords)
    }

    @Test
    fun everyWubiVersionHasItsOwnShippedFile() {
        AssetInstaller.installIfNeeded(context)
        val files = (0..2).map { BundledDictionaries.wubi(context, it) }

        assertEquals(3, files.filter { it.isFile }.toSet().size)
    }

    private fun logged(): String {
        val written = ByteArrayOutputStream()
        diagnosticLog(context) { false }.export(written)
        return written.toString("UTF-8")
    }

    private fun spoilThePinyinDictionary() {
        SettingsStore(context).setBool(SettingKeys.GeneralDiagnosticLog.STORAGE, true)
        AssetInstaller.installIfNeeded(context)
        BundledDictionaries.pinyin(context).writeText("not a dictionary")
    }

    @Test
    fun aShippedDictionaryThatDoesNotOpenIsLoggedAndStopsADebugBuild() {
        spoilThePinyinDictionary()

        assertThrows(IllegalStateException::class.java) {
            MsimeEngine().use { BundledDictionaries.open(it, context) }
        }
        assertTrue("engine dictionary_failed" in logged())
    }

    @Test
    fun aReleaseBuildOnlyLogsIt() {
        spoilThePinyinDictionary()
        context.applicationInfo.flags = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE.inv()

        MsimeEngine().use { BundledDictionaries.open(it, context) }

        assertTrue("engine dictionary_failed" in logged())
    }

    @Test
    fun dictionariesThatOpenLeaveNoFailureBehind() {
        SettingsStore(context).setBool(SettingKeys.GeneralDiagnosticLog.STORAGE, true)

        MsimeEngine().use {
            BundledDictionaries.open(it, context)
            BundledDictionaries.loadWubi(it, context, 0)
            BundledDictionaries.loadZhuyin(it, context)
        }

        assertFalse("dictionary_failed" in logged())
    }

    private companion object {
        const val PAGE = 50
    }
}

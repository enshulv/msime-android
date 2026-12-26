package app.msime.android.upgrade

import android.content.Context
import app.msime.android.R
import app.msime.android.ime.phraseNotes
import app.msime.android.ime.translationNotes
import app.msime.android.settings.SettingKeys
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LegacyTranslationTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val old = LegacyFixture(
        appFiles = context.filesDir,
        preferences = context.getSharedPreferences("msime_settings", Context.MODE_PRIVATE)
    )
    private val chinese = SettingKeys.GeneralCandidateTranslations.STORAGE
    private val english = SettingKeys.GeneralEnglishCandidateTranslations.STORAGE

    private fun glossBackup() = backupWith("""{"candidate_english_gloss":true}""")

    private fun phraseBackup() = backupWith("""{"scheme":"quanpin"}""")

    private fun imported(bytes: ByteArray) {
        val result = releasedDataTarget(context).use { old.upgrade().importExport(bytes, it) }
        assertEquals(ImportResult.IMPORTED, result)
    }

    private fun backupWith(preferences: String): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            listOf(
                "manifest.json" to """{"format":"msime-android-backup","version":1,"app_version":"0.11.0"}""",
                "preferences.json" to """{"format":"p","version":1,"preferences":$preferences}"""
            ).forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    private fun upgraded() {
        releasedDataTarget(context).use { old.run(it) }
    }

    private fun ownFile() = old.write("user/custom_translations.txt", "水杉\tmetasequoia\n# 注\nfir\t冷杉\n")

    private fun switched() = old.settings.all[chinese] to old.settings.all[english]

    @Test
    fun offlineGlossesThatWereTurnedOnStayOnBothWays() {
        old.preferences("""{"candidate_translations":false,"candidate_english_gloss":true}""")

        upgraded()

        assertEquals(true to true, switched())
    }

    @Test
    fun theOldDefaultOfCandidateTranslationsAloneTurnsNothingOn() {
        old.preferences("""{"candidate_translations":true,"candidate_english_gloss":false}""")

        upgraded()

        assertFalse(old.settings.contains(chinese))
        assertFalse(old.settings.contains(english))
        assertEquals(emptyList<String>(), translationNotes(context, old.upgrade()))
    }

    @Test
    fun candidateTranslationsWithAnOwnFileStaysOnAndTheFileIsCounted() {
        old.preferences("""{"candidate_translations":true,"candidate_english_gloss":false}""")
        ownFile()

        upgraded()

        assertEquals(true to true, switched())
        assertEquals(
            listOf(context.getString(R.string.released_data_translation_entries, 2)),
            translationNotes(context, old.upgrade())
        )
    }

    @Test
    fun anOwnFileWithBothSwitchesOffIsOnlyReported() {
        old.preferences("""{"candidate_translations":false,"candidate_english_gloss":false}""")
        ownFile()

        upgraded()

        assertFalse(old.settings.contains(chinese))
        assertEquals(1, translationNotes(context, old.upgrade()).size)
    }

    @Test
    fun aSwitchTheUserAlreadySetHereIsLeftAlone() {
        old.settings.edit().putBoolean(chinese, false).commit()
        old.preferences("""{"candidate_english_gloss":true}""")

        upgraded()

        assertEquals(false to true, switched())
    }

    @Test
    fun aSwitchThatWouldSendThroughAChosenServiceIsNotTurnedOn() {
        old.settings.edit().putString(SettingKeys.TranslationProvider.STORAGE, "tencent").commit()
        old.preferences("""{"candidate_english_gloss":true}""")

        upgraded()

        assertFalse(old.settings.contains(chinese))
        assertEquals(true, old.settings.all[english])
        assertTrue("kept_off:$chinese" in old.upgrade().unsupported())
    }

    private fun capital() = context.getString(R.string.released_data_phrases_capital)

    private fun phrase() = old.journal { operation("quick", "dz", "示例路 2 号", weight = 10, updatedAt = 3) }

    @Test
    fun theNotesSayACapitalKNoLongerOpensThePhrases() {
        old.preferences("""{"scheme":"quanpin"}""")
        phrase()

        upgraded()

        assertTrue(capital() in phraseNotes(context, old.upgrade()))
        old.settings.edit().putBoolean(SettingKeys.AndroidUppercaseLiteral.STORAGE, false).commit()
        assertFalse(capital() in phraseNotes(context, old.upgrade()))
    }

    @Test
    fun aCutShortBackupIsCalledIncomplete() {
        val whole = phraseBackup()
        for (length in listOf(4, 40, whole.size / 3, whole.size / 2, whole.size - 30, whole.size - 1)) {
            val result = releasedDataTarget(context).use {
                old.upgrade().importExport(whole.copyOf(length), it)
            }
            assertEquals("cut at $length of ${whole.size}", ImportResult.DAMAGED, result)
        }
    }

    private fun choose(vararg providers: String) {
        val editor = old.settings.edit()
        providers.forEach { editor.putString(it, "tencent") }
        editor.commit()
    }

    @Test
    fun anImportDoesNotTurnOnADirectionWithAChosenServiceThoughTheOtherWasAllowed() {
        choose(SettingKeys.TranslationProvider.STORAGE, SettingKeys.TranslationEnglishProvider.STORAGE)
        old.settings.edit().putBoolean(english, true).commit()

        imported(glossBackup())

        assertFalse(old.settings.contains(chinese))
        assertEquals(true, old.settings.all[english])
        assertTrue("kept_off:$chinese" in old.upgrade().unsupported())
    }

    @Test
    fun theUpgradeDoesNotTurnOnEnglishWhenItHasAChosenService() {
        choose(SettingKeys.TranslationEnglishProvider.STORAGE)
        old.preferences("""{"candidate_english_gloss":true}""")

        upgraded()

        assertFalse(old.settings.contains(english))
        assertEquals(true, old.settings.all[chinese])
    }

    @Test
    fun anImportDoesNotTurnOnEnglishWhenItHasAChosenService() {
        choose(SettingKeys.TranslationEnglishProvider.STORAGE)

        imported(glossBackup())

        assertFalse(old.settings.contains(english))
        assertEquals(true, old.settings.all[chinese])
    }

    @Test
    fun aWordListThatBeginsWithTheLettersPkIsStillRead() {
        imported("PK赛\tsai\t5\n示例\tshili\t3\n".toByteArray())
    }
}

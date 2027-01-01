package app.msime.android.upgrade

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import app.msime.android.engine.enterMode
import app.msime.android.ime.ReleasedDataActivity
import app.msime.android.ime.awaitPacks
import app.msime.android.ime.offersPhraseSwitch
import app.msime.android.ime.phraseNotes
import app.msime.android.service.ServiceHarness
import app.msime.android.service.engineOrNull
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.upgradeRecords
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

private const val APART = """{"mixed_input":{"quick_phrase":false}}"""
private const val PHRASE = "示例路 2 号"
private const val COMMON = "稍后回复你"

@RunWith(RobolectricTestRunner::class)
class LegacyPhraseSwitchTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val old = LegacyFixture(
        appFiles = context.filesDir,
        preferences = context.getSharedPreferences("msime_settings", Context.MODE_PRIVATE)
    )
    private val switch = SettingKeys.UtilityQuickPhraseCandidates.STORAGE

    private fun upgraded() {
        releasedDataTarget(context).use { old.run(it) }
    }

    private fun offered(keys: String): List<String> {
        val keyboard = ServiceHarness()
        awaitPacks()
        keyboard.type(keys)
        return keyboard.service.engineOrNull!!.candidates().map { it.text }.take(9)
    }

    private fun backup(vararg extra: Pair<String, String>, quick: Boolean = true): ByteArray {
        val overlay = """{"type":"overlay","data":{"kind":"quick","code":"dz","word":"$PHRASE","weight":10,""" +
            """"deleted":false,"user_inserted":true,"updated_at":5}}"""
        val rows = listOfNotNull(
            """{"type":"header","format":"msime-dictionary-snapshot","version":1}""",
            overlay.takeIf { quick }
        ).joinToString("") { it + "\n" }
        val footer =
            """{"type":"footer","records":${if (quick) 2 else 1},"sha256":"${digest(rows.toByteArray())}"}""" + "\n"
        val entries = mapOf(
            "manifest.json" to """{"format":"msime-android-backup","version":1,"app_version":"0.11.0"}""",
            "preferences.json" to """{"format":"p","version":1,"preferences":$APART}""",
            "dictionary.ndjson" to rows + footer
        ) + extra
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    private fun digest(bytes: ByteArray) =
        java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun apart(scheme: String) = old.preferences("""{"scheme":"$scheme","mixed_input":{"quick_phrase":false}}""")

    private fun common() =
        old.write("CommonPhrases.json", """{"phrases":[{"id":"1","text":"$COMMON","pack":null}],"packs":[]}""")

    private fun coded() = old.journal { operation("quick", "dz", PHRASE, weight = 10, updatedAt = 3) }

    private fun listed(keys: String): List<String> {
        val keyboard = ServiceHarness()
        check(keyboard.service.engineOrNull!!.enterMode('K'))
        keyboard.type(keys)
        return keyboard.service.engineOrNull!!.candidates().map { it.text }
    }

    private fun notes() = phraseNotes(context, old.upgrade())

    private fun said(id: Int) = context.getString(id)

    @Test
    fun onlyCommonPhrasesLeaveTheShuangpinWordFirstAndAreListedByTheMode() {
        apart("shuangpin")
        common()

        upgraded()

        assertEquals("存", offered("cy").first())
        assertEquals(false, old.settings.all[switch])
        assertEquals(listOf(COMMON), listed("cy"))
    }

    @Test
    fun onlyCommonPhrasesLeaveTheQuanpinWordFirst() {
        apart("quanpin")
        common()

        upgraded()

        assertEquals("采用", offered("cy").first())
        assertFalse(COMMON in offered("cyy"))
        assertEquals(listOf(COMMON), listed("cy"))
    }

    @Test
    fun aPhraseWithItsOwnCodeIsInTheFirstPageAndCommonOnesComeByTheirNewCode() {
        apart("quanpin")
        coded()
        common()

        upgraded()

        assertTrue(PHRASE in offered("dz"))
        assertTrue(COMMON in offered("cyy"))
        assertEquals("采用", offered("cy").first())
        assertTrue(said(R.string.released_data_phrases_in_candidates) in notes())
        assertTrue(said(R.string.released_data_phrases_common_code) in notes())
        assertEquals(context.getString(R.string.released_data_phrases_brought, 2), notes().first())
    }

    private fun shareRecordsWithTheApp() {
        val editor = upgradeRecords(context).edit()
        for ((key, value) in old.state.all) {
            when (value) {
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is String -> editor.putString(key, value)
                is Set<*> -> editor.putStringSet(key, value.filterIsInstance<String>().toSet())
            }
        }
        editor.commit()
    }

    private fun labelled(view: View, label: String): View? = when {
        view is TextView && view.text.toString() == label -> view
        view is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { labelled(view.getChildAt(it), label) }
        else -> null
    }

    @Test
    fun theSwitchOfferedOnTheOldDataPageOpensOnTheSettingsPageThatHasIt() {
        apart("quanpin")
        coded()
        upgraded()
        shareRecordsWithTheApp()
        val screen = Robolectric.buildActivity(ReleasedDataActivity::class.java).setup().get()

        labelled(screen.window.decorView, said(R.string.released_data_phrases_setting))!!.performClick()

        val opened = shadowOf(screen).nextStartedActivity
        assertEquals("tools", opened.getStringExtra(SettingsActivity.EXTRA_DESIGN_PAGE))
        assertEquals(SettingKeys.UtilityQuickPhraseCandidates.KEY, opened.getStringExtra(SettingsActivity.EXTRA_ANCHOR))
    }

    @Test
    fun underWubiTheNotesSayTheSchemeCannotTypeThem() {
        apart("wubi")
        coded()

        upgraded()

        assertEquals(
            listOf(
                context.getString(R.string.released_data_phrases_brought, 1),
                said(R.string.released_data_phrases_other_scheme)
            ),
            notes()
        )
        assertFalse(offersPhraseSwitch(context, old.upgrade()))
    }

    private fun deleted() =
        old.journal { operation("quick", "dz", PHRASE, operation = "delete", weight = 0, updatedAt = 9) }

    @Test
    fun aDeletedExampleAloneIsNoPhraseAtAll() {
        apart("quanpin")
        deleted()

        upgraded()

        assertFalse(old.settings.contains(switch))
        assertEquals(emptyList<String>(), notes())
    }

    @Test
    fun aDeletedExampleDoesNotCountAsAPhraseWithItsOwnCode() {
        apart("quanpin")
        deleted()
        common()

        upgraded()

        assertEquals(false, old.settings.all[switch])
        assertEquals(context.getString(R.string.released_data_phrases_brought, 1), notes().first())
    }

    @Test
    fun anEnabledPhraseTableBesideCommonPhrasesKeepsThemInTheCandidates() {
        old.preferences(
            """{"mixed_input":{"quick_phrase":false},"plugins":{"phrase_tables":["my-0a1b2c3d"]}}"""
        )
        old.write(
            "plugins/phrase_table/my-0a1b2c3d/plugin.toml",
            "schema_version = 1\nkind = \"phrase_table\"\nid = \"my-0a1b2c3d\"\nname = \"我的短语表\"\n" +
                "version = \"1.0.0\"\nlicense = \"NOASSERTION\"\n\n[[phrases]]\nkey = \"dz\"\ntext = \"$PHRASE\"\n"
        )
        common()

        upgraded()

        assertTrue(PHRASE in offered("dz"))
        assertFalse(old.settings.contains(switch))
    }

    @Test
    fun withNoPhraseToBringNothingIsWrittenOrSaid() {
        apart("quanpin")

        upgraded()

        assertFalse(old.settings.contains(switch))
        assertEquals(emptyList<String>(), notes())
    }

    @Test
    fun aSwitchTheUserTurnedOffInThisAppStaysOff() {
        apart("quanpin")
        coded()
        old.settings.edit().putBoolean(switch, false).commit()

        upgraded()

        assertEquals(false, old.settings.all[switch])
        assertFalse(offersPhraseSwitch(context, old.upgrade()))
    }

    @Test
    fun aBackupBringsItsPhraseIntoTheCandidatesAndDoesNotReopenALaterChoice() {
        releasedDataTarget(context).use { old.upgrade().importExport(backup(), it) }

        assertTrue(PHRASE in offered("dz"))
        assertTrue(said(R.string.released_data_phrases_in_candidates) in notes())

        old.settings.edit().putBoolean(switch, false).commit()
        releasedDataTarget(context).use { old.upgrade().importExport(backup(), it) }

        assertEquals(false, old.settings.all[switch])
    }

    @Test
    fun aBackupWithOnlyCommonPhrasesKeepsThemOutOfTheCandidates() {
        releasedDataTarget(context).use {
            old.upgrade().importExport(backup("phrases.json" to """{"phrases":["$COMMON"]}""", quick = false), it)
        }

        assertEquals(false, old.settings.all[switch])
        assertEquals(listOf(COMMON), listed("cy"))
    }

    private fun importBackup() {
        val result = releasedDataTarget(context).use { old.upgrade().importExport(backup(), it) }
        assertEquals(ImportResult.IMPORTED, result)
    }

    @Test
    fun aLaterBackupWithItsOwnCodesReopensWhatTheUpgradeClosed() {
        apart("quanpin")
        common()
        upgraded()
        assertEquals(false, old.settings.all[switch])

        importBackup()

        assertEquals(true, old.settings.all[switch])
        assertTrue(PHRASE in offered("dz"))
    }

    @Test
    fun aLaterBackupLeavesAChoiceTheUserHadMadeBeforeTheUpgrade() {
        old.settings.edit().putBoolean(switch, false).commit()
        apart("quanpin")
        common()
        upgraded()

        importBackup()

        assertEquals(false, old.settings.all[switch])
    }
}

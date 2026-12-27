package app.msime.android.ime

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import app.msime.android.settings.upgradeRecords
import app.msime.android.skin.SkinDesign
import app.msime.android.skin.SkinLibrary
import app.msime.android.upgrade.Category
import java.io.File
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class ReleasedDataActivityTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @After
    fun tearDown() {
        upgradeRecords(context).edit().clear().commit()
    }

    private fun shown(): List<String> {
        val activity = Robolectric.buildActivity(ReleasedDataActivity::class.java).setup().get()
        return texts(activity.window.decorView)
    }

    private fun texts(view: View): List<String> = when (view) {
        is TextView -> listOf(view.text.toString())
        is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    @Test
    fun withoutOldDataOnlyTheFileImportIsOffered() {
        val shown = shown()

        assertTrue(context.getString(R.string.released_data_none) in shown)
        assertTrue(context.getString(R.string.released_data_how_to_export) in shown)
        assertTrue(context.getString(R.string.released_data_import) in shown)
        assertTrue(context.getString(R.string.released_data_remove) !in shown)
    }

    @Test
    fun broughtSkinsAreSaidNotToShowOnTheKeyboardYet() {
        val old = File(context.filesDir, "bootstrap/state/preferences.json")
        old.parentFile!!.mkdirs()
        old.writeText("""{"format_version":1,"revision":1,"preferences":{}}""")
        val editor = upgradeRecords(context).edit()
        Category.values().forEach { editor.putBoolean("done_${it.name}", true) }
        editor.commit()
        SkinLibrary.of(context).save("蓝", SkinDesign())

        assertTrue(context.getString(R.string.released_data_skins_waiting) in shown())
    }

    @Test
    fun skinsBroughtFromAnOldBackupAreSaidToComeWithoutTheirPhotos() {
        upgradeRecords(context).edit().putStringSet("notices", setOf("backup_skins_brought:2")).commit()

        assertTrue(shown().any { "2 套皮肤" in it && "不含皮肤里的照片" in it })
    }

    @Test
    fun whileSomethingIsStillToBeBroughtOverRemovalIsNotOffered() {
        val book = File(context.filesDir, "bootstrap/state/vocabulary-wordbooks/mine.json")
        book.parentFile!!.mkdirs()
        book.writeText("{}")

        val shown = shown()

        assertTrue(shown.any { "暂时不能清理" in it })
        assertTrue(context.getString(R.string.released_data_remove) !in shown)
    }

    @Test
    @Config(qualifiers = "en")
    fun aSwitchKeptOffIsNamedInTheLanguageOfTheScreen() {
        upgradeRecords(context).edit()
            .putStringSet("unsupported", setOf("kept_off:voice_input.voice_input@doubao"))
            .commit()

        assertTrue(shown().any { "Voice input" in it && "Doubao" in it })
    }

    @Test
    fun switchedOffPhraseTablesAreNamedAndOfferedBack() {
        val table = File(context.filesDir, "bootstrap/state/plugins/phrase_table/my-1/plugin.toml")
        table.parentFile!!.mkdirs()
        table.writeText("schema_version = 1\nkind = 'phrase_table'\nid = 'my-1'\nname = '地址表'\n")
        upgradeRecords(context).edit().putStringSet("unsupported", setOf("disabled_phrases:1")).commit()

        val shown = shown()

        assertTrue(shown.any { "地址表" in it && "1" in it })
        assertTrue(context.getString(R.string.released_data_add_phrases) in shown)
    }

    @Test
    fun keysPausedAfterRepeatedFailuresDoNotPromiseAnotherStart() {
        upgradeRecords(context).edit().putString("failed_SECRETS", "IOException").putInt("fails_SECRETS", 3).commit()

        val secrets = context.getString(R.string.released_data_secrets)

        assertTrue("“$secrets”连续 3 次没有导入成功，已暂停自动重试，可以点「再试一次」" in shown())
    }

    @Test
    fun keysThatAreStillWaitingSayWhatTheyWaitFor() {
        upgradeRecords(context).edit().putString("failed_SECRETS", "IllegalStateException").commit()

        val shown = shown()

        assertTrue(shown.any { "服务密钥" in it && "词库" in it })
        assertFalse(shown.any { "0 次" in it })
    }

    @Test
    fun keysWaitingForTheSettingsSaySo() {
        upgradeRecords(context).edit().putString("failed_SECRETS", "waiting_settings").commit()

        assertTrue(shown().any { "服务密钥" in it && "设置导入完" in it })
    }

    @Test
    fun aDamagedOldFileIsNamedOnThePage() {
        upgradeRecords(context).edit()
            .putStringSet("unsupported", setOf("broken_file:android-settings.json"))
            .commit()

        assertTrue(shown().any { "android-settings.json" in it && "无痕" in it && "要用请打开" in it })
    }

    @Test
    fun failedKindsAndMissingFeaturesAreListed() {
        upgradeRecords(context).edit()
            .putString("failed_WORDS", "SQLiteException")
            .putInt("fails_WORDS", 2)
            .putStringSet(
                "unsupported",
                setOf("scheme:korean", "secret:voice_input.asr_token_custom", "kept_off:voice_input.voice_input@openai")
            )
            .commit()

        val shown = shown()

        val words = context.getString(R.string.released_data_words)
        assertTrue(context.getString(R.string.released_data_failed, words, 2) in shown)
        assertTrue(context.getString(R.string.released_data_scheme, "korean") in shown)
        assertTrue(context.getString(R.string.released_data_secret, "voice_input.asr_token_custom") in shown)
        assertTrue(shown.any { "语音输入" in it && "OpenAI" in it })
    }
}

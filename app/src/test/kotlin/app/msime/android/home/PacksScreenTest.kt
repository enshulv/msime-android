package app.msime.android.home

import android.app.Activity
import android.content.Intent
import android.net.Uri
import app.msime.android.data.dataExecutor
import app.msime.android.packs.PackKind
import app.msime.android.packs.PackStore
import app.msime.android.packs.ZipItem
import app.msime.android.packs.commandManifest
import app.msime.android.packs.item
import app.msime.android.packs.manifest
import app.msime.android.packs.phraseManifest
import app.msime.android.packs.symbolManifest
import app.msime.android.packs.writeZip
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import java.io.File
import java.util.concurrent.CountDownLatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh")
class PacksScreenTest {
    private val filesDir: File get() = RuntimeEnvironment.getApplication().filesDir

    private fun installed(path: String, manifest: String) {
        val directory = File(filesDir, "packs/$path").apply { mkdirs() }
        File(directory, "plugin.toml").writeText(manifest)
    }

    private fun page(): PacksActivity = Robolectric.buildActivity(PacksActivity::class.java).setup().get()

    private fun names(activity: PacksActivity) = activity.screen().filter { it == "甲" || it == "乙" }

    private fun choose(label: String) = requireNotNull(dialog()).listView.run {
        val at = (0 until adapter.count).first { adapter.getItem(it).toString() == label }
        performItemClick(this, at, at.toLong())
    }

    private fun two() {
        installed("phrase_table/a", manifest("phrase_table", "a", "[[phrases]]\nkey = \"a\"\ntext = \"x\"", "甲"))
        installed("symbol_set/b", symbolManifest("b").replace("示例包", "乙"))
    }

    @Test
    fun packsAreListedWithWhatCannotBeUsed() {
        two()
        installed("music/m", manifest("music", "m", ""))
        installed("phrase_table/bad", "kind = ")
        val screen = page().screen()
        assertTrue(screen.toString(), "甲" in screen && "乙" in screen)
        assertTrue(screen.toString(), "另有 1 个这里用不上" in screen)
        assertTrue(screen.toString(), "bad" in screen && "短语表 · 读不出来" in screen)
    }

    @Test
    fun aPackShowsItsLicenseAndCanBeDeleted() {
        installed("phrase_table/demo", phraseManifest())
        val activity = page()
        activity.tap("示例包")
        choose("查看详情")
        assertTrue(dialogText(), "CC0-1.0" in dialogText())
        dialog()?.dismiss()
        activity.tap("示例包")
        choose("删除")
        confirm()
        assertTrue(PackStore.at(filesDir).listing().packs.isEmpty())
    }

    @Test
    fun aPackCanBeMovedDown() {
        two()
        val activity = page()
        assertEquals(listOf("甲", "乙"), names(activity))
        activity.tap("甲")
        choose("下移")
        assertEquals(listOf("乙", "甲"), names(activity))
    }

    @Test
    fun aSymbolSetCanBeTurnedOn() {
        installed("symbol_set/arrows", symbolManifest())
        val activity = page()
        assertTrue(activity.screen().toString(), "符号集 · 未启用" in activity.screen())
        activity.tap("示例包")
        choose("启用")
        assertTrue(activity.screen().toString(), "符号集 · 已启用" in activity.screen())
        assertEquals(listOf("arrows"), PackStore.at(filesDir).enabled(PackKind.SYMBOL_SET).map { it.id })
    }

    @Test
    fun aKeySoundPackIsChosenFromOneListWithTheBuiltInOnes() {
        val settings = SettingsStore(RuntimeEnvironment.getApplication())
        settings.setInt(SettingKeys.AndroidSoundMode.STORAGE, SettingsStore.FEEDBACK_DISABLED)
        val activity = page()
        assertTrue(activity.screen().toString(), "系统按键音" in activity.screen())

        activity.tap("按键音效")
        choose("打字机")

        assertEquals("msime-typewriter", PackStore.at(filesDir).chosenSound())
        assertEquals(SettingsStore.FEEDBACK_ENABLED, settings.soundMode())

        activity.tap("按键音效")
        choose("系统按键音")

        assertNull(PackStore.at(filesDir).chosenSound())
    }

    @Test
    fun anEnabledCommandTableWithCommandModeOffOffersToTurnItOn() {
        installed("command_table/sig", commandManifest())
        val settings = SettingsStore(RuntimeEnvironment.getApplication())
        val activity = page()
        val notice = "指令模式没开，启用的指令表用不上"
        assertTrue(activity.screen().toString(), notice !in activity.screen())

        activity.tap("示例包")
        choose("启用")

        assertTrue(activity.screen().toString(), notice in activity.screen())
        assertEquals(false, settings.getBool("utility.command", false))

        activity.tap(notice)

        assertEquals(true, settings.getBool("utility.command", false))
        assertTrue(activity.screen().toString(), notice !in activity.screen())
    }

    @Test
    fun aPackThatCannotBeReadIsNamedAndCanBeDeleted() {
        installed("phrase_table/bad", "kind = ")
        val activity = page()

        activity.tap("bad")
        confirm()

        assertTrue(!File(filesDir, "packs/phrase_table/bad").exists())
        assertTrue(activity.screen().toString(), "bad" !in activity.screen())
    }

    @Test
    fun aFullDiskIsSaidAndThePackCanStillBeDeleted() {
        installed("phrase_table/demo", phraseManifest())
        File(filesDir, "packs/state.json.tmp").mkdirs()
        val activity = page()

        activity.tap("示例包")
        choose("启用")
        assertEquals("写入失败，请检查存储空间", ShadowToast.getTextOfLatestToast())

        activity.tap("示例包")
        choose("删除")
        confirm()
        assertTrue(!File(filesDir, "packs/phrase_table/demo").exists())
    }

    private fun importing(activity: PacksActivity, vararg items: ZipItem) {
        val archive = File(RuntimeEnvironment.getApplication().cacheDir, "chosen.zip").writeZip(items.toList())
        activity.tap("导入插件包")
        val asked = shadowOf(activity).nextStartedActivityForResult
        shadowOf(activity).receiveResult(asked.intent, Activity.RESULT_OK, Intent().setData(Uri.fromFile(archive)))
        repeat(2) {
            dataExecutorIdle()
            ShadowLooper.idleMainLooper()
        }
    }

    private fun dataExecutorIdle() {
        val done = CountDownLatch(1)
        dataExecutor.execute { done.countDown() }
        done.await()
    }

    private fun phraseFile() = File(filesDir, "packs/phrase_table/demo/plugin.toml").readText()

    @Test
    fun importingAPackThatIsInstalledAsksFirst() {
        installed("phrase_table/demo", phraseManifest(text = "旧的"))
        val activity = page()

        importing(activity, item("plugin.toml", phraseManifest(text = "新的")))
        decline()
        dataExecutorIdle()
        assertTrue("旧的" in phraseFile())

        importing(activity, item("plugin.toml", phraseManifest(text = "新的")))
        confirm()
        dataExecutorIdle()
        ShadowLooper.idleMainLooper()
        assertTrue("新的" in phraseFile())
    }

    private fun codeTable(text: String) = manifest("helpcode", "ab", "[helpcode]\ntable = \"table.txt\"") to text

    private fun installedTable(text: String) {
        installed("helpcode/ab", codeTable(text).first)
        File(filesDir, "packs/helpcode/ab/table.txt").writeText(text)
    }

    private val custom get() = File(filesDir, "helpcode/custom/ab.txt")

    @Test
    fun aTableOfTheUsersOwnIsNotOverwrittenWithoutAsking() {
        installedTable("阿=ek\n")
        custom.parentFile?.mkdirs()
        custom.writeText("阿=aa\n")
        val activity = page()

        activity.tap("示例包")
        choose("用作全拼辅助码")
        decline()

        assertEquals("阿=aa\n", custom.readText())
    }

    private fun copied(): PacksActivity {
        installedTable("阿=ek\n")
        val activity = page()
        activity.tap("示例包")
        choose("用作全拼辅助码")
        assertEquals("阿=ek\n", custom.readText())
        return activity
    }

    @Test
    fun replacingACodePackRefreshesItsCopy() {
        val activity = copied()

        importing(activity, item("plugin.toml", codeTable("").first), item("table.txt", "阿=zz\n"))
        confirm()
        dataExecutorIdle()
        ShadowLooper.idleMainLooper()
        assertEquals("阿=zz\n", custom.readText())
    }

    @Test
    fun deletingACodePackTakesItsCopyAlong() {
        val activity = copied()

        activity.tap("示例包")
        choose("删除")
        confirm()
        assertTrue(!custom.exists())
    }

    @Test
    fun aWordbookIsSaidToBeKeptAndNotYetUsable() {
        installed("wordbook/cet", manifest("wordbook", "cet", "[wordbook]\nfile = \"words.tsv\""))
        File(filesDir, "packs/wordbook/cet/words.tsv").writeText("a\t甲\n")

        val screen = page().screen()

        assertTrue(screen.toString(), "单词本 · 已保存，背单词功能还没有，暂时用不上" in screen)
    }
}

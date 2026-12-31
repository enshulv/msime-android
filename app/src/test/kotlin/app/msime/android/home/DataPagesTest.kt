package app.msime.android.home

import android.content.Context
import app.msime.android.R
import app.msime.android.data.backup.ModelCounts
import app.msime.android.data.backup.Restore
import app.msime.android.data.backup.Written
import app.msime.android.services.sync.SyncOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class DataPagesTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val preferences get() = context.getSharedPreferences("msime_settings", Context.MODE_PRIVATE)

    private fun backup() = Robolectric.buildActivity(BackupActivity::class.java).setup().get()

    private fun sync() = Robolectric.buildActivity(SyncActivity::class.java).setup().get()

    @Test
    fun theBackupPageOffersEverythingAndTheWindowsImport() {
        val screen = backup().screen()
        assertFalse(screen.any { "暂时不在备份里" in it })
        assertTrue(screen.any { "Windows" in it })
        assertTrue("清除用户数据" in screen)
    }

    @Test
    fun theBackupPageSaysPacksAreInTheBackupAndTheSyncPageThatTheyDoNotSync() {
        assertTrue("备份包含「我的插件」里装的插件包和它们的启用状态。" in backup().screen())
        preferences.edit().putString("sync.backend", "webdav").commit()
        assertTrue("插件包不随同步上传；换手机时用备份与恢复带过去。" in sync().screen())
    }

    private fun clearUserData(): BackupActivity {
        val page = backup()
        page.tap("清除用户数据")
        confirm()
        confirm()
        return page
    }

    @Test
    fun clearingAlsoDropsTheDictionaryStillWaitingToBeImported() {
        val waiting = context.filesDir.resolve("user_dict.tsv")
        waiting.writeText("甲\tjia\t1\n")
        val screen = clearUserData().screen()
        assertFalse(waiting.exists())
        assertTrue(screen.toString(), screen.any { "已清除" in it })
    }

    @Test
    fun aClearThatLeavesSomethingBehindIsReported() {
        val stuck = context.filesDir.resolve("user_dict.tsv")
        assertTrue(stuck.resolve("held").apply { parentFile!!.mkdirs() }.createNewFile())
        val screen = clearUserData().screen()
        assertTrue(screen.toString(), screen.any { "没有清干净" in it })
    }

    @Test
    fun anExportThatLeftSkinsOutSaysHowMany() {
        val complete = context.describeExport(Written())
        val short = context.describeExport(Written(skinsLeftOut = 2))

        assertEquals(context.getString(R.string.backup_exported), complete)
        assertTrue("2 套皮肤" in short)
        assertEquals(context.getString(R.string.backup_export_failed), context.describeExport(null))
    }

    @Test
    fun theBackupPageSaysDownloadedModelsAreNotInTheBackup() {
        assertTrue(backup().screen().any { it.startsWith("备份不带下载或导入的模型和词典") })
    }

    @Test
    fun theSyncPageKeepsTestingWithTheConnectionAndUploadingWithTheSnapshots() {
        assertFalse(context.getString(R.string.sync_section_connection) in sync().screen())
        preferences.edit().putString("sync.backend", "webdav").commit()
        val screen = sync().screen()
        val order = listOf(
            R.string.design_page_sync,
            R.string.sync_section_connection,
            R.string.sync_webdav_url,
            R.string.sync_test,
            R.string.sync_section_snapshots,
            R.string.sync_upload,
            R.string.sync_interval
        ).map { screen.indexOf(context.getString(it)) }

        assertTrue("$order $screen", -1 !in order)
        assertEquals(order.sorted(), order)
    }

    @Test
    fun theModelSwitchSaysHowMuchTheInstalledModelsTake() {
        Class.forName("app.msime.android.resources.AppResourcesKt").getDeclaredField("shared")
            .apply { isAccessible = true }
            .set(null, null)
        preferences.edit().putString("sync.backend", "webdav").commit()
        assertTrue(sync().screen().any { it.startsWith("本机没有装可下载的模型和词典") })
        val home = context.noBackupFilesDir.resolve("resources/english-phrases")
        home.resolve("g1").mkdirs()
        home.resolve("g1/english_phrases.msd").writeBytes(ByteArray(3_000_000))
        home.resolve("current").writeText("g1\nv\n")

        val note = sync().screen().single { it.startsWith("本机装着") }

        assertTrue(note, "3.00 MB" in note)
    }

    @Test
    fun modelsThatDidNotTravelAreCountedOnTheResultPages() {
        val activity = sync()
        val uploaded = activity.describeUpload(SyncOutcome.Done(Written(skinsLeftOut = 1, modelsFailed = 2)))
        assertTrue(uploaded, "1 套皮肤" in uploaded && "2 项模型或词典没传上去" in uploaded)
        val restored = activity.describe(
            Restore.Done(
                emptyList(),
                emptyList(),
                context.filesDir,
                emptyList(),
                models = ModelCounts(failed = 4, noSpace = 3, unknown = 5, busy = 6, unlisted = true)
            )
        )
        val lines = listOf(
            "4 项模型或词典下载",
            "3 项模型或词典因空间不足",
            "5 项模型或词典这个版本认不出",
            "6 项模型或词典正在下载",
            "没能读出远端"
        )
        for (line in lines) {
            assertTrue(restored, line in restored)
        }
    }

    @Test
    fun resettingSettingsNeedsOneConfirmation() {
        preferences.edit().putBoolean("opt_full_width", true).commit()
        val page = backup()
        page.tap("恢复默认设置")
        decline()
        assertTrue(preferences.getBoolean("opt_full_width", false))
        page.tap("恢复默认设置")
        confirm()
        assertFalse(preferences.contains("opt_full_width"))
    }

    @Test
    fun syncShowsOnlyTheFieldsOfTheChosenBackend() {
        val page = sync()
        assertFalse(page.screen().any { it == "WebDAV 地址" || it == "S3 端点" })
        preferences.edit().putString("sync.backend", "webdav").commit()
        val dav = sync()
        assertTrue("WebDAV 地址" in dav.screen())
        assertFalse("S3 端点" in dav.screen())
        preferences.edit().putString("sync.backend", "s3").commit()
        val s3 = sync()
        assertTrue("S3 端点" in s3.screen())
        assertFalse("WebDAV 地址" in s3.screen())
    }

    @Test
    fun switchingSyncOnExplainsWhatIsSentAndCancellingLeavesItOff() {
        preferences.edit().putString("sync.backend", "webdav")
            .putString("sync.webdav_url", "https://dav.example.com/me").commit()
        val page = sync()
        page.tap("启用同步")
        val notice = dialogText()
        assertTrue(notice, "dav.example.com" in notice)
        assertTrue(notice, "凭据不会上传" in notice)
        assertTrue(notice, "设置、用户词与短语、输入统计、自定义文件、词库文本。" in notice)
        decline()
        assertFalse(preferences.getBoolean("sync.enabled", false))
        page.tap("启用同步")
        confirm()
        assertTrue(preferences.getBoolean("sync.enabled", false))
    }

    @Test
    fun anUnencryptedAddressIsPointedOut() {
        preferences.edit().putString("sync.backend", "webdav")
            .putString("sync.webdav_url", "http://dav.example.com").commit()
        assertTrue(sync().screen().any { "没有加密" in it })
    }

    @Test
    fun anEmptyCredentialIsShownAsNotFilled() {
        preferences.edit().putString("sync.backend", "webdav").commit()
        val screen = sync().screen()
        assertEquals("未填写", screen[screen.indexOf("WebDAV 密码") + 1])
    }
}

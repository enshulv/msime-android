package app.msime.android.home

import android.app.Application
import android.content.DialogInterface
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import app.msime.android.R
import app.msime.android.data.dataExecutor
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.ui.ExternalEntries
import app.msime.android.skin.Look
import app.msime.android.skin.SkinChoice
import app.msime.android.skin.SkinDesign
import app.msime.android.skin.SkinLibrary
import app.msime.android.skin.SkinPhoto
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
class SkinsActivityTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val library = SkinLibrary.of(app)
    private val choice = SkinChoice.of(app)

    @Before
    fun clear() {
        SettingsStore(app).raw().edit().clear().commit()
        File(app.filesDir, SkinLibrary.DIRECTORY).deleteRecursively()
        ShadowDialog.reset()
    }

    @After
    fun tearDown() = clear()

    private fun open(): SkinsActivity = Robolectric.buildActivity(SkinsActivity::class.java).setup().get()

    private fun all(view: View): List<View> = listOf(view) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()

    private fun SkinsActivity.texts(): List<String> =
        all(findViewById(android.R.id.content)).filterIsInstance<TextView>().map { it.text.toString() }

    private fun SkinsActivity.press(text: String) {
        var view: View = all(findViewById(android.R.id.content))
            .filterIsInstance<TextView>()
            .first { it.text.toString() == text }
        while (!view.hasOnClickListeners()) view = view.parent as View
        view.performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun SkinsActivity.more(name: String) {
        all(findViewById(android.R.id.content))
            .first { it.contentDescription?.toString() == getString(R.string.skins_more, name) }
            .performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun dialog() = ShadowDialog.getLatestDialog() as AlertDialog

    private fun message() = dialog().findViewById<TextView>(android.R.id.message)!!.text.toString()

    private fun pick(label: String) {
        val list = dialog().listView
        val position = (0 until list.adapter.count).first { list.adapter.getItem(it).toString() == label }
        list.performItemClick(null, position, position.toLong())
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun accept() {
        dialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun anEmptyLibrarySaysSoAndStillOffersImport() {
        val texts = open().texts()

        assertTrue("还没有保存的皮肤" in texts)
        assertTrue("导入皮肤文件" in texts)
        assertTrue("键盘上还不能使用皮肤，这里的选择先记下来" in texts)
    }

    @Test
    fun tappingASkinChoosesItForTheModeShown() {
        val id = library.save("蓝", SkinDesign(accent = 0xFF))!!
        val page = open()

        page.press("深色键盘")
        page.press("蓝")

        assertEquals(Look.Design(id, SkinDesign(accent = 0xFF)), choice.chosen(true))
        assertEquals(Look.Theme("auto"), choice.chosen(false))
        assertTrue("✓ 蓝" in page.texts())
        page.press("浅色键盘")
        assertTrue("蓝" in page.texts())
    }

    @Test
    fun theBuiltInColoursOfAModeCanBeChosenAndFollowingClearsIt() {
        val page = open()
        assertTrue("✓ 跟随键盘主题" in page.texts())
        assertTrue("浅色" in page.texts())
        assertFalse("夜青" in page.texts())

        page.press("纸白")

        assertEquals(Look.Theme("paper"), choice.chosen(false))
        assertTrue("✓ 纸白" in page.texts())
        page.press("跟随键盘主题")
        assertNull(choice.picked(false))
        page.press("深色键盘")
        assertTrue("夜青" in page.texts())
        assertFalse("纸白" in page.texts())
    }

    @Test
    fun aSkinCanBeRenamed() {
        library.save("旧名", SkinDesign())
        val page = open()

        page.more("旧名")
        pick("改名")
        dialog().window!!.decorView.let { all(it) }.filterIsInstance<EditText>().single().setText("新名")
        accept()

        assertEquals(listOf("新名"), library.list().map { it.name })
        assertTrue("新名" in page.texts())
    }

    @Test
    fun aNameThatIsTooLongIsRefused() {
        library.save("旧名", SkinDesign())
        val page = open()

        page.more("旧名")
        pick("改名")
        all(dialog().window!!.decorView).filterIsInstance<EditText>().single().setText("字".repeat(33))
        accept()

        assertEquals("名字要有 1 到 32 个字", message())
        assertEquals(listOf("旧名"), library.list().map { it.name })
    }

    @Test
    fun deletingAsksFirstAndDropsTheChoiceThatNamedIt() {
        val id = library.save("蓝", SkinDesign())!!
        choice.choose(false, Look.Design(id, SkinDesign()))
        val page = open()

        page.more("蓝")
        pick("删除")
        assertTrue("跟随键盘主题" in message())
        assertEquals(1, library.list().size)
        accept()

        assertEquals(0, library.list().size)
        assertNull(choice.picked(false))
    }

    @Test
    fun anExportWithAPhotoSaysSoAndOneWithoutDoesNotAsk() {
        library.save("照片", SkinDesign(photo = SkinPhoto(byteArrayOf(-1, -40, -1))))
        library.save("素色", SkinDesign())
        val page = open()

        page.more("照片")
        pick("导出")
        assertTrue("照片" in message())
        assertNull(shadowOf(page).nextStartedActivityForResult)

        ShadowDialog.reset()
        page.more("素色")
        pick("导出")
        assertFalse(ShadowDialog.getLatestDialog().isShowing)
    }

    @Test
    fun theExportedFileNameHasNoCharactersAFileCannotHave() {
        library.save("a/b:c d?", SkinDesign())
        val page = open()

        page.more("a/b:c d?")
        pick("导出")

        val name = shadowOf(page).nextStartedActivityForResult.intent.getStringExtra(Intent.EXTRA_TITLE)!!
        assertTrue(name, Regex("msime-a_b_c_d_-\\d{8}-\\d{4}\\.json").matches(name))
    }

    @Test
    fun theChosenFileReceivesTheSkin() {
        val id = library.save("蓝", SkinDesign(accent = 0xFF))!!
        val file = File(app.cacheDir, "out.json")

        open().writeExport(Uri.fromFile(file), id)
        settle()

        assertEquals("蓝", JSONArray(file.readText()).getJSONObject(0).getString("name"))
    }

    @Test
    fun aPreviewIsReadOnlyOnceItIsDrawn() {
        library.save("一", SkinDesign(background = 0x112233))
        library.save("二", SkinDesign(background = 0x445566))
        val page = open()
        val previews = page.views().mapNotNull { it.background as? LazyPreview }
        assertEquals(listOf(null, null), previews.map { it.shown })

        previews.first().draw(Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)))
        settle()

        assertEquals(0xFF112233.toInt(), (previews.first().shown as ColorDrawable).color)
        assertNull(previews.last().shown)
    }

    private fun SkinsActivity.views(): List<View> = all(findViewById(android.R.id.content))

    private fun settle() {
        val done = CountDownLatch(1)
        dataExecutor.execute { done.countDown() }
        assertTrue(done.await(10, TimeUnit.SECONDS))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun anImportSaysHowManyCameInWereSkippedAndFailed() {
        library.save("有", SkinDesign(), "a")
        val page = open()

        page.importText(
            """[{"id":"a","name":"有","design":{}},{"id":"b","name":"新","design":{}},{"id":"c"}]"""
        )
        settle()

        assertEquals("新增 1 套，跳过 1 套，失败 1 套", message())
        assertTrue("新" in page.texts())
    }

    @Test
    fun aFullLibrarySaysWhereToMakeRoom() {
        repeat(200) { library.save("s$it", SkinDesign()) }
        val page = open()

        page.importText("""[{"id":"x","name":"新","design":{}}]""")
        settle()

        assertTrue(message(), "删掉一些" in message())
    }

    @Test
    fun aFileThatIsNoSkinFileSaysSo() {
        val page = open()

        page.importText("not json")
        settle()
        assertEquals("读不出这个皮肤文件，请选本应用导出的 JSON", message())
        page.importText(null)
        settle()
        assertEquals("读不出这个皮肤文件，请选本应用导出的 JSON", message())
    }

    @Test
    fun thePageIsListedWithTheKeyboardThemeSettings() {
        val entry = ExternalEntries.load(app).single { it.component.className == SkinsActivity::class.java.name }

        assertEquals("键盘主题", entry.section)
        assertEquals("我的皮肤", entry.item.title)
    }
}

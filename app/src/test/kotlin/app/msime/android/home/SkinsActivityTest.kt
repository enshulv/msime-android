package app.msime.android.home

import android.app.Application
import android.content.DialogInterface
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ScrollView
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
import app.msime.android.skin.paint.SkinPhotos
import app.msime.android.theme.ThemeManager
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.time.Duration
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream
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

private const val REFRESHES_ONE_ACTION_CAN_CHAIN = 2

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

    private fun open(): SkinsActivity =
        Robolectric.buildActivity(SkinsActivity::class.java).setup().get().also { settle() }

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
        settle()
    }

    private fun SkinsActivity.tap(text: String) {
        var view: View = all(findViewById(android.R.id.content))
            .filterIsInstance<TextView>()
            .first { it.text.toString() == text }
        while (!view.hasOnClickListeners()) view = view.parent as View
        view.performClick()
    }

    private fun SkinsActivity.more(name: String) {
        all(findViewById(android.R.id.content))
            .first { it.contentDescription?.toString() == getString(R.string.skins_more, name) }
            .performClick()
        settle()
    }

    private fun dialog() = ShadowDialog.getLatestDialog() as AlertDialog

    private fun message() = dialog().findViewById<TextView>(android.R.id.message)!!.text.toString()

    private fun pick(label: String) {
        val list = dialog().listView
        val position = (0 until list.adapter.count).first { list.adapter.getItem(it).toString() == label }
        list.performItemClick(null, position, position.toLong())
        settle()
    }

    private fun accept() {
        dialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        settle()
    }

    @Test
    fun aPendingModeSwitchCannotSaveAnOldTileToTheOtherMode() {
        val screen = open()
        screen.press("浅色键盘")
        val busy = CountDownLatch(1)
        dataExecutor.execute { busy.await(10, TimeUnit.SECONDS) }
        try {
            screen.tap("深色键盘")
            if ("纸白" in screen.texts()) screen.tap("纸白")
            assertNull(choice.picked(true))
        } finally {
            busy.countDown()
            settle()
        }
    }

    @Test
    fun openingWithACustomSkinChecksFileMetadataOffTheUiThread() {
        val design = SkinDesign(accent = 0xFF)
        val id = requireNotNull(library.save("蓝", design))
        choice.choose(false, Look.Design(id, design))
        val reads = CopyOnWriteArrayList<Looper?>()
        SkinLibrary.onStamp = { reads.add(Looper.myLooper()) }
        try {
            open()
            assertTrue(reads.isNotEmpty())
            assertTrue(reads.none { it == Looper.getMainLooper() })
        } finally {
            SkinLibrary.onStamp = {}
        }
    }

    @Test
    fun theGridOffersTheExistingThemesForEachMode() {
        val screen = open()
        screen.press("浅色键盘")
        screen.press("宣纸")
        assertEquals(Look.Theme("xuanzhi_light"), choice.chosen(false))
        screen.press("深色键盘")
        screen.press("墨")
        assertEquals(Look.Theme("ink"), choice.chosen(true))
        assertEquals(Look.Theme("xuanzhi_light"), choice.chosen(false))
    }

    @Test
    fun lightSkinChoicesShareARowAndShowTheirKeyboardColours() {
        val screen = open()
        screen.press("浅色键盘")
        val names = all(screen.findViewById(android.R.id.content)).filterIsInstance<TextView>()
        val paper = names.first { it.text == "纸白" }
        val light = names.first { it.text == "浅色" }
        assertTrue(paper.parent === light.parent)
        assertTrue(paper.compoundDrawables[1] != null)
        assertTrue(light.compoundDrawables[1] != null)
    }

    @Test
    fun skinPreviewShowsTheSelectedModeAndOpensPractice() {
        val screen = open()
        fun preview() = screen.findViewById<ViewGroup>(R.id.settings_preview)
        screen.press(screen.getString(R.string.skins_dark))
        settle()
        assertTrue(ThemeManager.isDark(preview().getChildAt(0).context))
        screen.press(screen.getString(R.string.skins_light))
        settle()
        assertFalse(ThemeManager.isDark(preview().getChildAt(0).context))
        preview().performClick()
        assertEquals(HomeActivity::class.java.name, shadowOf(screen).nextStartedActivity.component?.className)
    }

    @Test
    fun anEmptyLibrarySaysSoAndStillOffersImport() {
        val texts = open().texts()

        assertTrue("还没有保存的皮肤" in texts)
        assertTrue("导入皮肤文件" in texts)
    }

    @Test
    fun tappingASkinChoosesItForTheModeShown() {
        val id = library.save("蓝", SkinDesign(accent = 0xFF))!!
        val page = open()

        page.press("深色键盘")
        page.press("蓝")
        drawn()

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
    fun theSkinsAreReadOffTheMainThread() {
        library.save("一", SkinDesign())

        val busy = CountDownLatch(1)
        dataExecutor.execute { busy.await(10, TimeUnit.SECONDS) }
        val page = Robolectric.buildActivity(SkinsActivity::class.java).setup().get()
        assertFalse("一" in page.texts())

        busy.countDown()
        settle()
        assertTrue("一" in page.texts())
    }

    @Test
    fun manyPhotoSkinsAreDecodedOffTheMainThreadAndOnlyWhileOnScreen() {
        val png = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="
        )
        repeat(60) { number ->
            val bytes = png.copyOf(500_000).also { it[it.lastIndex] = number.toByte() }
            library.save("皮肤$number", SkinDesign(photo = SkinPhoto(bytes)))
        }
        val decodedOn = CopyOnWriteArrayList<Looper?>()
        SkinPhotos.onDecode = { decodedOn.add(Looper.myLooper()) }
        try {
            val controller = Robolectric.buildActivity(SkinsActivity::class.java).setup()
            val page = controller.get()
            drawn()
            val previews = page.views().mapNotNull { it.background as? LazyPreview }
            fun held() = previews.withIndex().filter { it.value.shown != null }.map { it.index }

            assertEquals(60, previews.size)
            val first = page.views().first { it.background === previews.first() }
            val scroll = page.views().filterIsInstance<ScrollView>().first { first in all(it) }
            val rect = android.graphics.Rect()
            first.getDrawingRect(rect)
            scroll.offsetDescendantRectToMyCoords(first, rect)
            scroll.scrollTo(0, rect.top)
            drawn()
            val atTop = held()
            assertTrue("$atTop", atTop.size in 1..8)

            scroll.scrollTo(0, scroll.getChildAt(0).height)
            drawn()
            val atBottom = held()
            assertTrue("$atBottom", atBottom.size in 1..8 && 59 in atBottom && 0 !in atBottom)
            assertTrue(decodedOn.isNotEmpty() && decodedOn.none { it == Looper.getMainLooper() })

            controller.pause().stop()
            assertEquals(emptyList<Int>(), held())
        } finally {
            SkinPhotos.onDecode = {}
        }
    }

    private fun SkinsActivity.views(): List<View> = all(findViewById(android.R.id.content))

    private fun drawn() = repeat(4) { settle() }

    private fun settle() = repeat(REFRESHES_ONE_ACTION_CAN_CHAIN) { runDataThreadThenMain() }

    private fun runDataThreadThenMain() {
        val done = CountDownLatch(1)
        dataExecutor.execute { done.countDown() }
        assertTrue(done.await(10, TimeUnit.SECONDS))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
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

        assertEquals("主题", entry.section)
        assertEquals("我的皮肤", entry.item.title)
    }

    @Test
    fun theBuiltInLooksShowWhileTheDataThreadIsStillBusy() {
        val busy = CountDownLatch(1)
        dataExecutor.execute { busy.await(10, TimeUnit.SECONDS) }
        val page = Robolectric.buildActivity(SkinsActivity::class.java).setup().get()

        assertTrue("跟随键盘主题" in page.texts().joinToString())

        busy.countDown()
        settle()
    }

    @Test
    fun importingAPhotoTooLargeToShowSaysSo() {
        val photo = Base64.getEncoder().encodeToString(blankPng(5000, 5000))
        val page = Robolectric.buildActivity(SkinsActivity::class.java).setup().get()
        settle()

        page.importText("""[{"id":"big","name":"大图","design":{"photo":"$photo"}}]""")
        settle()

        assertTrue(message(), "有 1 套的照片像素太多" in message())
        assertEquals(1, library.list().size)
    }

    @Test
    fun aTappedSkinIsReadOffTheMainThread() {
        library.save("甲", SkinDesign(), "a")
        val page = Robolectric.buildActivity(SkinsActivity::class.java).setup().get()
        drawn()
        val card = page.views().first { view ->
            view is ViewGroup && view.hasOnClickListeners() && "甲" in all(view).filterIsInstance<TextView>()
                .map { it.text.toString() }
        }
        val busy = CountDownLatch(1)
        dataExecutor.execute { busy.await(10, TimeUnit.SECONDS) }

        card.performClick()
        assertNull(choice.picked(page.shownDark()))

        busy.countDown()
        drawn()
        assertTrue(choice.picked(page.shownDark()) is Look.Design)
    }

    @Test
    fun aTappedSkinIsStillChosenWhenThePageClosesBeforeItIsRead() {
        library.save("甲", SkinDesign(), "a")
        val controller = Robolectric.buildActivity(SkinsActivity::class.java).setup()
        val page = controller.get()
        drawn()
        val dark = page.shownDark()
        val busy = CountDownLatch(1)
        dataExecutor.execute { busy.await(10, TimeUnit.SECONDS) }

        page.tap("甲")
        page.finish()
        controller.pause().stop().destroy()
        busy.countDown()
        drawn()

        assertTrue(choice.picked(dark) is Look.Design)
    }

    @Test
    fun aLookPickedAfterASkinStillBeingReadWins() {
        library.save("甲", SkinDesign(), "a")
        val page = Robolectric.buildActivity(SkinsActivity::class.java).setup().get()
        drawn()
        val busy = CountDownLatch(1)
        dataExecutor.execute { busy.await(10, TimeUnit.SECONDS) }

        page.tap("甲")
        page.tap("纸白")
        busy.countDown()
        drawn()

        assertEquals(Look.Theme("paper"), choice.picked(page.shownDark()))
    }

    private fun SkinsActivity.shownDark() = ThemeManager.isDark(this)

    private fun blankPng(width: Int, height: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val png = DataOutputStream(out)
        png.write(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10))
        fun chunk(type: String, body: ByteArray) {
            val named = type.toByteArray() + body
            png.writeInt(body.size)
            png.write(named)
            png.writeInt(CRC32().apply { update(named) }.value.toInt())
        }
        val size = ByteBuffer.allocate(13).putInt(width).putInt(height).put(byteArrayOf(8, 0, 0, 0, 0))
        chunk("IHDR", size.array())
        val rows = ByteArrayOutputStream()
        DeflaterOutputStream(rows).use { packed -> repeat(height) { packed.write(ByteArray(width + 1)) } }
        chunk("IDAT", rows.toByteArray())
        chunk("IEND", ByteArray(0))
        return out.toByteArray()
    }
}

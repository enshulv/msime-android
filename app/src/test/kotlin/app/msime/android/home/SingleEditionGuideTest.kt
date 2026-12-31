package app.msime.android.home

import android.app.Activity
import android.content.pm.PackageInfo
import app.msime.android.settings.ReleasedEdition
import app.msime.android.settings.markEditionImported
import app.msime.android.settings.upgradeRecords
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.w3c.dom.Element

private const val IMPORT = "导入旧版数据"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class SingleEditionGuideTest {
    private val app = RuntimeEnvironment.getApplication()

    private fun install(name: String) = shadowOf(app.packageManager)
        .installPackage(PackageInfo().apply { packageName = name })

    private fun open() = openFromLauncher()

    private fun Activity.guide(): String = screen().joinToString("\n")

    private fun Activity.offered(): Boolean = IMPORT in screen()

    private fun explained(): String {
        val home = open()
        home.tap(IMPORT)
        return dialogText()
    }

    @Test
    fun nothingIsSaidWithoutAnOldEdition() {
        assertFalse(open().offered())
        selectThisKeyboard()
        assertFalse(open().offered())
    }

    @Test
    fun anOldEditionAddsOneLineAndTheExplanationWaitsBehindIt() {
        install("app.msime.android.wubi")

        for (ready in listOf(false, true)) {
            if (ready) selectThisKeyboard()
            val home = open()

            assertTrue(home.offered())
            assertFalse("导出备份" in home.guide())

            home.tap(IMPORT)
            val words = dialogText()
            assertTrue(words, "五笔版" in words && "导出备份" in words && "卸载" in words)
            assertFalse(words, "学过的词带不过来" in words)
        }
    }

    @Test
    fun aJapaneseEditionIsToldThatLearnedWordsStayBehind() {
        install("app.msime.android.japanese")

        assertTrue("学过的词带不过来" in explained())
    }

    @Test
    fun aVietnameseEditionIsToldThereIsNoSuchLanguageHere() {
        install("app.msime.android.vietnamese")

        assertTrue("本应用没有这种语言" in explained())
    }

    @Test
    fun aGuideClosedOnTheLauncherPageStaysClosedOnTheTryItPage() {
        install("app.msime.android.wubi")
        selectThisKeyboard()
        open().tap(IMPORT)

        decline()

        assertFalse(Robolectric.buildActivity(HomeActivity::class.java).setup().get().offered())
    }

    @Test
    fun theImportLineStandsApartFromTheGroupAboveIt() {
        install("app.msime.android.wubi")

        val home = open()

        val gap = home.cardAround(IMPORT).topOnPage - home.cardAround("高级").bottomOnPage
        assertEquals(home.groupGap(), gap)
    }

    @Test
    fun aClosedGuideStaysClosed() {
        install("app.msime.android.wubi")
        val home = open()
        home.tap(IMPORT)

        decline()

        assertFalse(home.offered())
        assertFalse(open().offered())
    }

    @Test
    fun anImportedEditionIsNoLongerGuided() {
        install("app.msime.android.wubi")
        install("app.msime.android.zhuyin")
        upgradeRecords(app).markEditionImported(ReleasedEdition.WUBI)

        val words = explained()

        assertTrue(words, "注音版" in words)
        assertFalse(words, "五笔版" in words)

        upgradeRecords(app).markEditionImported(ReleasedEdition.ZHUYIN)

        assertFalse(open().offered())
    }

    @Test
    fun goingOnFromTheExplanationOpensTheOldDataPage() {
        install("app.msime.android.pinyin")
        val home = open()
        home.tap(IMPORT)

        confirm()

        val intent = shadowOf(home).nextStartedActivity
        assertEquals(app.packageName, intent.`package`)
        assertEquals(
            "app.msime.android.ime.ReleasedDataActivity",
            app.packageManager.resolveActivity(intent, 0)!!.activityInfo.name
        )
    }

    @Test
    fun onlyTheSixEditionsAreDeclaredAsVisible() {
        val manifest = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/AndroidManifest.xml"))
        val queries = manifest.getElementsByTagName("queries").item(0) as Element
        val declared = queries.getElementsByTagName("package")
        val names = (0 until declared.length).map { (declared.item(it) as Element).getAttribute("android:name") }
        val permissions = manifest.getElementsByTagName("uses-permission")

        assertEquals(
            listOf("pinyin", "wubi", "japanese", "zhuyin", "vietnamese", "tibetan").map { "app.msime.android.$it" },
            names
        )
        assertEquals(names, ReleasedEdition.values().map { it.packageName })
        assertFalse(
            (0 until permissions.length).any {
                (permissions.item(it) as Element).getAttribute("android:name").endsWith("QUERY_ALL_PACKAGES")
            }
        )
    }
}

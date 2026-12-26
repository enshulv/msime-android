package app.msime.android.home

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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class SingleEditionGuideTest {
    private val app = RuntimeEnvironment.getApplication()

    private fun install(name: String) = shadowOf(app.packageManager)
        .installPackage(PackageInfo().apply { packageName = name })

    private fun open() = Robolectric.buildActivity(HomeActivity::class.java).setup().get()

    private fun HomeActivity.guide(): String = screen().joinToString("\n")

    @Test
    fun nothingIsSaidWithoutAnOldEdition() {
        assertFalse("去导入" in open().screen())
    }

    @Test
    fun theGuideNamesTheInstalledEditionAndSaysHowToBringItsDataOver() {
        install("app.msime.android.wubi")

        val screen = open()

        assertTrue("去导入" in screen.screen())
        assertTrue("知道了" in screen.screen())
        assertTrue("五笔版" in screen.guide())
        assertTrue("导出备份" in screen.guide())
        assertTrue("卸载" in screen.guide())
        assertFalse("学过的词带不过来" in screen.guide())
    }

    @Test
    fun aJapaneseEditionIsToldThatLearnedWordsStayBehind() {
        install("app.msime.android.japanese")

        assertTrue("学过的词带不过来" in open().guide())
    }

    @Test
    fun aVietnameseEditionIsToldThereIsNoSuchLanguageHere() {
        install("app.msime.android.vietnamese")

        assertTrue("本应用没有这种语言" in open().guide())
    }

    @Test
    fun aClosedGuideStaysClosed() {
        install("app.msime.android.wubi")
        val screen = open()

        screen.tap("知道了")

        assertFalse("去导入" in screen.screen())
        assertFalse("去导入" in open().screen())
    }

    @Test
    fun anImportedEditionIsNoLongerGuided() {
        install("app.msime.android.wubi")
        install("app.msime.android.zhuyin")
        upgradeRecords(app).markEditionImported(ReleasedEdition.WUBI)

        val screen = open()

        assertTrue("注音版" in screen.guide())
        assertFalse("五笔版" in screen.guide())

        upgradeRecords(app).markEditionImported(ReleasedEdition.ZHUYIN)

        assertFalse("去导入" in open().screen())
    }

    @Test
    fun theImportButtonOpensTheOldDataPage() {
        install("app.msime.android.pinyin")
        val screen = open()

        screen.tap("去导入")

        val intent = shadowOf(screen).nextStartedActivity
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

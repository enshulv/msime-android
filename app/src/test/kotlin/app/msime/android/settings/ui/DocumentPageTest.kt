package app.msime.android.settings.ui

import android.view.ContextThemeWrapper
import android.widget.LinearLayout
import android.widget.TextView
import app.msime.android.R
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val LONGEST_VIEW = 8000

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DocumentPageTest {
    private fun licencePage(): List<String> {
        val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_Msime)
        val page = LinearLayout(context)
        DocumentPage.build(context, page, DocumentPage.LICENSES)
        return (0 until page.childCount).map { (page.getChildAt(it) as? TextView)?.text?.toString().orEmpty() }
    }

    private fun words(text: String) = text.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")

    @Test
    fun theLicencePageDoesNotShowTheMarkupCommentsOfTheNoticeFiles() {
        val shown = licencePage()

        assertTrue(shown.any { "NOTICE" in it })
        assertEquals(emptyList<String>(), shown.filter { "<!--" in it })
    }

    @Test
    fun everyLicenceTextInTheRepositoryCanBeReadInFull() {
        val shown = words(licencePage().joinToString("\n"))
        val texts = File("../licenses").listFiles().orEmpty()

        assertTrue(texts.isNotEmpty())
        assertEquals(emptyList<String>(), texts.filterNot { words(it.readText()) in shown }.map { it.name })
    }

    @Test
    fun theProjectIsUnderTheOfficialGplThreeTextAndItCanBeReadInFull() {
        val project = File("../LICENSE")

        assertTrue(project.readBytes().contentEquals(File("../licenses/GPL-3.0.txt").readBytes()))
        assertTrue(words(project.readText()) in words(licencePage().joinToString("\n")))
    }

    @Test
    fun theLgplTextOfTheAdaptedShellCanStillBeReadInFull() {
        val lgpl = words(File("../LICENSE-fcitx5-android-LGPL-2.1.txt").readText())

        assertTrue("GNU LESSER GENERAL PUBLIC LICENSE Version 2.1" in lgpl)
        assertTrue(lgpl in words(licencePage().joinToString("\n")))
    }

    @Test
    @Config(qualifiers = "en")
    fun theEnglishStatementNamesTheLicenceAndWhereTheSourceIs() {
        val statement = licencePage().first()

        assertTrue("released under GPL-3.0-only" in statement)
        assertTrue("under MPL-2.0" in statement)
        assertTrue("https://github.com/metasequoiaime/msime-android" in statement)
    }

    @Test
    fun whereTheHelpCodeTablesComeFromCanBeReadOnTheLicencePage() {
        val shown = words(licencePage().joinToString("\n"))
        val texts = File("src/main/assets/helpcode").listFiles().orEmpty().filter { it.extension == "md" }

        assertTrue(texts.isNotEmpty())
        assertEquals(emptyList<String>(), texts.filterNot { words(it.readText()) in shown }.map { it.name })
    }

    @Test
    fun noSingleViewHasToLayOutAWholeLongText() {
        assertEquals(emptyList<Int>(), licencePage().map { it.length }.filter { it > LONGEST_VIEW })
    }
}

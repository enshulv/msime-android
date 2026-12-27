package app.msime.android.settings.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticesTest {
    @Test
    fun creditsAreReadPerAssetWithTheirEscapesUndone() {
        val registry = """
            |[[asset]]
            |path = "a/one.msd"
            |source = "s"
            |license = "MIT"
            |credits = ["say \"as is\"", "two, with a comma", "back\\slash"]
            |
            |[[asset]]
            |path = "a/two.txt"
            |source = "s"
            |license = "MIT"
        """.trimMargin()

        assertEquals(
            listOf(listOf("say \"as is\"", "two, with a comma", "back\\slash"), emptyList()),
            Notices.assets(registry).map { it.credits }
        )
    }

    @Test
    fun everyCreditTheAboutPageReadsIsInTheNoticeFile() {
        val credits = Notices.assets(File("../contracts/assets.toml").readText()).flatMap { it.credits }
        val notice = File("../NOTICE.md").readText()

        assertTrue(credits.isNotEmpty())
        assertEquals(emptyList<String>(), credits.filterNot(notice::contains))
    }
}

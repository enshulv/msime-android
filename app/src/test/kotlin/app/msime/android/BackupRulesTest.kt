package app.msime.android

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element

class BackupRulesTest {
    private fun root(path: String): Element =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(path)).documentElement

    private fun Element.children(): List<Element> =
        (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }

    private fun includes(element: Element): List<String> = element.children().map {
        assertEquals("include", it.tagName)
        "${it.getAttribute("domain")}:${it.getAttribute("path")}"
    }

    private val settings = "sharedpref:msime_settings.xml"

    private val userData = listOf(
        "sharedpref:msime_clipboard.xml",
        "sharedpref:msime_recent.xml",
        "database:statistics.db",
        "file:userdata/",
        "file:user_dict.tsv",
        "file:custom_translations.txt",
        "file:shuangpin/custom/",
        "file:helpcode/custom/"
    )

    private val publishedUserDictionary = "file:user_dict.tsv"

    @Test
    fun theManifestDeclaresBothRuleSets() {
        val application = root("src/main/AndroidManifest.xml").children().single { it.tagName == "application" }
        assertEquals("true", application.getAttribute("android:allowBackup"))
        assertEquals("@xml/data_extraction_rules", application.getAttribute("android:dataExtractionRules"))
        assertEquals("@xml/backup_rules", application.getAttribute("android:fullBackupContent"))
    }

    private val released = listOf(
        "sharedpref:msime_upgrade.xml",
        "sharedpref:android-emoji-recents.xml",
        "sharedpref:android-symbol-recents.xml",
        "sharedpref:android-input-modes.xml",
        "file:runtime-options.json",
        "file:bootstrap/state/",
        "file:MSIME/"
    )

    @Test
    fun newAndroidSendsSettingsAndTheOldDictionaryToTheCloudAndEverythingToANewPhone() {
        val sections = root("src/main/res/xml/data_extraction_rules.xml").children().associateBy { it.tagName }
        assertEquals(setOf("cloud-backup", "device-transfer"), sections.keys)
        assertEquals(listOf(settings, publishedUserDictionary), includes(sections.getValue("cloud-backup")))
        assertEquals(listOf(settings) + userData + released, includes(sections.getValue("device-transfer")))
    }

    @Test
    fun oldAndroidKeepsTheSameTwoInTheCloudAndTheRestForANewPhone() {
        val rules = root("src/main/res/xml/backup_rules.xml")
        assertEquals("full-backup-content", rules.tagName)
        assertEquals(listOf(settings) + userData + released, includes(rules))
        assertEquals(
            includes(rules).map {
                if (it == settings || it == publishedUserDictionary) "" else "deviceToDeviceTransfer"
            },
            rules.children().map { it.getAttribute("requireFlags") }
        )
    }
}

package app.msime.android

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element

class BackupRulesTest {
    private val sources = File("src/main/java").walkTopDown()
        .filter { it.extension == "kt" }
        .groupBy({ it.nameWithoutExtension }, { it.readText() })

    private val builtInCopies = setOf("dict", "opencc", "helpcode")

    private val neverLeavesThePhone = setOf("sync", "fonts", "models")

    private val askedAgainOnANewPhone = setOf("msime_consent")

    private fun root(path: String): Element =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(path)).documentElement

    private fun Element.children(): List<Element> =
        (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }

    private fun includes(element: Element): List<String> = element.children().map {
        assertEquals("include", it.tagName)
        "${it.getAttribute("domain")}:${it.getAttribute("path")}"
    }

    private fun named(pattern: String): List<MatchResult> =
        sources.values.flatten().flatMap { Regex(pattern).findAll(it).toList() }

    private fun constants(owner: String, name: String): List<String> {
        val searched = sources[owner] ?: sources.values.flatten()
        val declared = Regex("""const val $name = "([^"]+)"""")
        val values = searched.flatMap { text -> declared.findAll(text).map { it.groupValues[1] } }
        check(values.isNotEmpty()) { "$owner.$name" }
        return values
    }

    private fun resolved(argument: String): List<String> = if (argument.startsWith("\"")) {
        listOf(argument.trim('"'))
    } else {
        constants(argument.substringBeforeLast('.', ""), argument.substringAfterLast('.'))
    }

    private fun opened(pattern: String): Set<String> = named(pattern).flatMap { resolved(it.groupValues[1]) }.toSet()

    private fun filesTheAppKeeps(): Set<String> =
        opened("""File\((?:[\w.]+\.)?filesDir, ("[^"$]+"|(?:[A-Z]\w*\.)?[A-Z_]+)\)""") - builtInCopies -
            neverLeavesThePhone

    private fun preferencesTheAppKeeps(): Set<String> =
        opened("""getSharedPreferences\(\s*("[^"]+"|(?:[A-Z]\w*\.)?[A-Z_]+),""") - askedAgainOnANewPhone

    private fun databasesTheAppKeeps(): Set<String> = opened("""SQLiteOpenHelper\(\s*context,\s*([A-Z_]+),""")

    private val settings = "sharedpref:msime_settings.xml"

    private val publishedUserDictionary = "file:user_dict.tsv"

    private fun userData(): Set<String> {
        val preferences = preferencesTheAppKeeps().map { "sharedpref:$it.xml" }
        val files = filesTheAppKeeps().map { if (it.contains('.')) "file:$it" else "file:$it/" }
        val databases = databasesTheAppKeeps().map { "database:$it" }
        return (preferences + files + databases).toSet() - settings
    }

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
        assertEquals(userData() + settings + released, includes(sections.getValue("device-transfer")).toSet())
    }

    @Test
    fun oldAndroidKeepsTheSameTwoInTheCloudAndTheRestForANewPhone() {
        val rules = root("src/main/res/xml/backup_rules.xml")
        assertEquals("full-backup-content", rules.tagName)
        assertEquals(userData() + settings + released, includes(rules).toSet())
        val everywhere = setOf(settings, publishedUserDictionary)
        assertEquals(
            includes(rules).map { if (it in everywhere) "" else "deviceToDeviceTransfer" },
            rules.children().map { it.getAttribute("requireFlags") }
        )
    }
}

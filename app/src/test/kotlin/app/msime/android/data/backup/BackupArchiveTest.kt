package app.msime.android.data.backup

import java.util.zip.ZipFile
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupArchiveTest {
    private val good = mapOf(
        "settings.json" to "{\"a\":1}",
        "userdata/snapshot.tsv" to "snapshot",
        "userdata/seeds/s1.tsv" to "seed",
        "custom_translations.txt" to "t",
        "shuangpin/custom/x.txt" to "s",
        "helpcode/custom/y.txt" to "h",
        "stats.json" to "{}",
        "dictionary/quanpin.txt" to "q",
        "models/big/m.bin" to "m"
    )

    private fun open(
        entries: Map<String, String>,
        manifestText: String? = manifest(entries),
        limits: BackupLimits = BackupLimits()
    ) = BackupArchive(limits).extract(zip(entries, manifestText), scratch())

    private fun rejected(
        entries: Map<String, String>,
        manifestText: String? = manifest(entries),
        limits: BackupLimits = BackupLimits()
    ) = (open(entries, manifestText, limits) as Extraction.Rejected).problem

    @Test
    fun aWellFormedBackupIsExtractedByPath() {
        val target = scratch()
        val result = BackupArchive().extract(zip(good), target) as Extraction.Accepted
        assertTrue(result.hasSettings)
        for ((path, text) in good) assertEquals(text, target.resolve(path).readText())
    }

    @Test
    fun whatTheWriterProducesTheReaderAccepts() {
        val source = scratch()
        val files = listOf("settings.json" to "{}", "userdata/snapshot.tsv" to "abc", "models/m" to "z".repeat(100000))
            .map { BackupFile(it.first, source.put(it.first, it.second)) }
        val target = scratch().resolve("out.zip")
        assertTrue(BackupArchive().write(files, target))
        val listed = ZipFile(target).use { z ->
            JSONObject(z.getInputStream(z.getEntry("manifest.json")).readBytes().decodeToString())
        }
        assertEquals("metasequoia-user-data", listed.getString("format"))
        assertEquals(1, listed.getInt("version"))
        assertEquals(3, listed.getJSONArray("items").length())
        assertTrue(BackupArchive().extract(target, scratch()) is Extraction.Accepted)
        assertTrue(target.parentFile!!.list()!!.toList() == listOf("out.zip"))
    }

    @Test
    fun aSingleChangedByteIsRefused() {
        val changed = good.toMutableMap().apply { put("custom_translations.txt", "u") }
        assertEquals(ArchiveProblem.MISMATCH, rejected(changed, manifest(good)))
    }

    @Test
    fun aListedFileThatIsAbsentOrAnUnlistedFileIsRefused() {
        assertEquals(ArchiveProblem.MISMATCH, rejected(good - "stats.json", manifest(good)))
        assertEquals(ArchiveProblem.MISMATCH, rejected(good, manifest(good - "stats.json")))
    }

    @Test
    fun aMissingManifestOrAnotherFormatIsRefused() {
        assertEquals(ArchiveProblem.NO_MANIFEST, rejected(good, null))
        assertEquals(ArchiveProblem.UNKNOWN_FORMAT, rejected(good, manifest(good, format = "other")))
        assertEquals(ArchiveProblem.UNKNOWN_FORMAT, rejected(good, "not json"))
        assertEquals(ArchiveProblem.NEWER_VERSION, rejected(good, manifest(good, version = 3)))
        val carryingPacks = zip(good, manifest(good, version = 2))
        assertTrue(BackupArchive().extract(carryingPacks, scratch()) is Extraction.Accepted)
    }

    @Test
    fun aFileThatIsNotAZipIsRefused() {
        val file = scratch().put("x.zip", "plain text")
        val result = BackupArchive().extract(file, scratch()) as Extraction.Rejected
        assertEquals(ArchiveProblem.NOT_ARCHIVE, result.problem)
    }

    @Test
    fun pathsThatEscapeOrAreNotListedAreRefused() {
        val bad = listOf(
            "../x", "/abs", "userdata/../x", "shuangpin/custom/../../x", "a\\b", "unknown.txt",
            "userdata/other.tsv", "userdata/seeds/a/b.tsv", "dictionary/other.txt", "models/"
        )
        for (path in bad) {
            val entries = good + (path to "x")
            val result = open(entries, manifest(entries))
            if (path.endsWith("/")) continue
            assertEquals(path, ArchiveProblem.BAD_PATH, (result as Extraction.Rejected).problem)
        }
    }

    @Test
    fun namesThatDifferOnlyInCaseAreRefused() {
        val entries = good + ("shuangpin/custom/X.TXT" to "other")
        assertEquals(ArchiveProblem.BAD_PATH, rejected(entries))
    }

    @Test
    fun aListThatEscapesIsRefusedEvenWithoutTheEntry() {
        val listed = good + ("../x" to "x")
        val problem = rejected(good, manifest(listed))
        assertTrue(problem == ArchiveProblem.BAD_PATH || problem == ArchiveProblem.MISMATCH)
    }

    @Test
    fun settingsThatAreNotJsonAreRefused() {
        val entries = good + ("settings.json" to "[oops")
        assertEquals(ArchiveProblem.BAD_SETTINGS, rejected(entries))
    }

    @Test
    fun theEntryAndSizeLimitsAreEnforced() {
        assertEquals(ArchiveProblem.TOO_MANY, rejected(good, limits = BackupLimits(maxEntries = 3)))
        assertEquals(ArchiveProblem.TOO_LARGE, rejected(good, limits = BackupLimits(maxContent = 5)))
        assertTrue(open(good, limits = BackupLimits(maxContent = 200, maxTotal = 1000)) is Extraction.Accepted)
        assertEquals(ArchiveProblem.TOO_LARGE, rejected(good, limits = BackupLimits(maxContent = 200, maxTotal = 20)))
    }

    @Test
    fun packsHaveTheirOwnLimitBesideTheContentLimit() {
        val entries = mapOf("settings.json" to "{}", "packs/sound/tap/key.wav" to "z".repeat(1000))
        assertTrue(open(entries, limits = BackupLimits(maxContent = 100, maxPacks = 1000)) is Extraction.Accepted)
        assertEquals(ArchiveProblem.TOO_LARGE, rejected(entries, limits = BackupLimits(maxPacks = 999)))
    }

    @Test
    fun aPackEntryMustSitInsideAPack() {
        val pack = good + mapOf("packs/state.json" to "{}", "packs/sound/tap/plugin.toml" to "a")
        assertTrue(open(pack) is Extraction.Accepted)
        for (path in listOf("packs/stray", "packs/sound/stray", "packs/sound/tap/../../x")) {
            assertEquals(path, ArchiveProblem.BAD_PATH, rejected(good + (path to "x")))
        }
    }

    @Test
    fun modelsDoNotCountTowardsTheContentLimit() {
        val entries = mapOf("settings.json" to "{}", "models/m" to "z".repeat(1000))
        assertTrue(open(entries, limits = BackupLimits(maxContent = 100, maxTotal = 2000)) is Extraction.Accepted)
    }

    @Test
    fun aDeclaredSizeSmallerThanTheContentIsRefusedWithoutWritingItAll() {
        val text = "z".repeat(100000)
        val lying = JSONObject(manifest(mapOf("settings.json" to text)))
        lying.getJSONArray("items").getJSONObject(0).put("size", 10)
        val target = scratch()
        val result = BackupArchive().extract(zip(mapOf("settings.json" to text), lying.toString()), target)
        assertEquals(ArchiveProblem.MISMATCH, (result as Extraction.Rejected).problem)
        assertTrue(!target.resolve("settings.json").exists() || target.resolve("settings.json").length() <= 8192 + 10)
    }

    @Test
    fun aWindowsBackupYieldsOnlyItsDictionaryTexts() {
        val entries = mapOf(
            "dictionary/quanpin.txt" to "q",
            "dictionary/wubi.txt" to "w",
            "skins/a.png" to "s",
            "config.ini" to "c"
        )
        val target = scratch()
        val result = BackupArchive().extract(zip(entries), target) as Extraction.Accepted
        assertTrue(!result.hasSettings)
        assertEquals(listOf("quanpin.txt", "wubi.txt"), target.resolve("dictionary").list()!!.sorted())
        assertTrue(!target.resolve("config.ini").exists())
    }

    @Test
    fun aWindowsBackupIsStillFullyVerified() {
        val entries = mapOf("dictionary/quanpin.txt" to "q", "config.ini" to "c")
        assertEquals(ArchiveProblem.MISMATCH, rejected(entries + ("config.ini" to "d"), manifest(entries)))
        assertEquals(ArchiveProblem.BAD_PATH, rejected(entries + ("../y" to "y")))
    }
}

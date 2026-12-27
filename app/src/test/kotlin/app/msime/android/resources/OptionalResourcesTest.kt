package app.msime.android.resources

import app.msime.android.net.Cancellation
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.Executor
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val ID = "words"

private const val DATA_RELEASE = "https://github.com/metasequoiaime/msime-android/releases/download/resources-v1/"

class OptionalResourcesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val good = "good words".toByteArray()
    private val newer = "newer words, longer".toByteArray()
    private val direct = Executor { it.run() }
    private val queued = ArrayDeque<Runnable>()
    private var served: ByteArray? = good
    private var served2: ((File, Cancellation, (Long) -> Unit) -> FetchResult)? = null
    private val asked = mutableListOf<String>()
    private var metered = false
    private var space = Long.MAX_VALUE

    private fun digest(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun single(
        content: ByteArray = good,
        url: String? = "https://example.invalid/words.dat",
        version: String = "1",
        rule: ImportRule = ImportRule.MATCHES_DIGEST,
        check: (File) -> Boolean = { true },
        sizeLimit: Long = 1L shl 20
    ) = ResourceSpec(
        ID, 0, 0, version, url, content.size.toLong(), digest(content), 0, 0,
        Unpack.Single("words.dat"), rule, check, sizeLimit
    )

    private fun zipSpec(archive: ByteArray, rule: ImportRule = ImportRule.MATCHES_DIGEST, sizeLimit: Long = 1L shl 20) =
        ResourceSpec(
            ID, 0, 0, "1", "https://example.invalid/words.zip", archive.size.toLong(), digest(archive),
            0, 0,
            Unpack.Zip(listOf(ZipMember(".model", "model", true), ZipMember("COPYING", "COPYING", false))), rule,
            sizeLimit = sizeLimit
        )

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { stream ->
            for ((name, content) in entries) {
                stream.putNextEntry(ZipEntry(name))
                stream.write(content)
            }
        }
        return out.toByteArray()
    }

    private val root by lazy { File(folder.root, "resources") }

    private fun store(spec: ResourceSpec, worker: Executor = direct) = OptionalResources(
        root,
        listOf(spec),
        { url, target, cancellation, progress ->
            asked.add(url)
            served2?.invoke(target, cancellation, progress) ?: served?.let {
                target.writeBytes(it)
                progress(it.size.toLong())
                FetchResult.DONE
            } ?: FetchResult.FAILED
        },
        { metered },
        direct,
        worker,
        { space }
    )

    private fun OptionalResources.fetch(consent: Boolean = false): InstallResult {
        var result: InstallResult? = null
        download(ID, consent) { result = it }
        return result!!
    }

    private fun OptionalResources.content(name: String = "words.dat") = ready(ID)!!.file(name).readBytes()

    private fun files() = root.walkTopDown().filter { it.isFile }.map { it.name }.toList().sorted()

    @Test
    fun nothingIsInstalledAndNothingIsFetchedUntilAsked() {
        val store = store(single())

        assertNull(store.ready(ID))
        assertEquals(ResourceState.Absent, store.state(ID))
        assertEquals(0, store.sizeBytes(ID))
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun aVerifiedDownloadBecomesReadyAndTellsListeners() {
        val store = store(single())
        var told = 0
        val watch = store.observe(ID) { told++ }

        assertEquals(InstallResult.INSTALLED, store.fetch())

        assertArrayEquals(good, store.content())
        assertEquals("1", store.ready(ID)!!.version)
        assertEquals(ResourceState.Installed("1", good.size.toLong()), store.state(ID))
        assertEquals(1, told)
        watch.close()
        store.delete(ID)
        assertEquals(1, told)
    }

    @Test
    fun aWrongDigestKeepsWhatWasThereAndLeavesNoHalfFile() {
        store(single()).fetch()
        served = "tampered".toByteArray()
        val store = store(single(newer, version = "2"))
        var told = 0
        store.observe(ID) { told++ }

        assertEquals(InstallResult.DIGEST_MISMATCH, store.fetch())

        assertArrayEquals(good, store.content())
        assertEquals("1", store.ready(ID)!!.version)
        assertEquals(listOf("current", "words.dat"), files())
        assertEquals(0, told)
    }

    @Test
    fun aFailedOrThrowingFetchLeavesNothingBehind() {
        served = null
        assertEquals(InstallResult.NETWORK, store(single()).fetch())
        assertEquals(emptyList<String>(), files())

        served2 = { target, _, _ ->
            target.writeBytes("half".toByteArray())
            throw java.io.IOException("cut")
        }
        assertEquals(InstallResult.STORAGE, store(single()).fetch())
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun noAddressMeansImportOnly() {
        val store = store(single(url = null))

        assertEquals(InstallResult.NO_SOURCE, store.fetch())
        assertEquals(emptyList<String>(), asked)
        assertEquals(InstallResult.INSTALLED, store.import(ID, good.inputStream()))
        assertArrayEquals(good, store.content())
    }

    @Test
    fun aMeteredNetworkNeedsASecondYes() {
        metered = true
        val store = store(single())

        assertEquals(InstallResult.NEEDS_METERED_CONSENT, store.fetch())
        assertEquals(emptyList<String>(), asked)
        assertEquals(InstallResult.INSTALLED, store.fetch(consent = true))
    }

    @Test
    fun tooLittleSpaceIsSaidBeforeAnythingIsFetched() {
        space = good.size.toLong() - 1
        val store = store(single())

        assertEquals(InstallResult.NO_SPACE, store.fetch())
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun cancellingDropsTheHalfFileAndKeepsTheOldOne() {
        store(single()).fetch()
        val store = store(single(newer, version = "2"))
        served2 = { target, cancellation, progress ->
            target.writeBytes(newer)
            progress(4)
            assertEquals(ResourceState.Downloading(4, newer.size.toLong()), store.state(ID))
            store.cancel(ID)
            assertTrue(cancellation.cancelled)
            FetchResult.DONE
        }

        assertEquals(InstallResult.CANCELLED, store.fetch())

        assertArrayEquals(good, store.content())
        assertEquals(listOf("current", "words.dat"), files())
        assertEquals(ResourceState.Installed("1", good.size.toLong()), store.state(ID))
    }

    @Test
    fun oneDownloadAtATimePerResource() {
        val store = store(single(), Executor { queued.addLast(it) })
        var first: InstallResult? = null
        store.download(ID, false) { first = it }

        assertEquals(InstallResult.BUSY, store.fetch())
        assertEquals(InstallResult.BUSY, store.import(ID, good.inputStream()))
        queued.removeFirst().run()

        assertEquals(InstallResult.INSTALLED, first)
        assertEquals(listOf("https://example.invalid/words.dat"), asked)
    }

    @Test
    fun deletingWhileDownloadingCancelsTheDownload() {
        val store = store(single(), Executor { queued.addLast(it) })
        var result: InstallResult? = null
        store.download(ID, false) { result = it }

        store.delete(ID)
        queued.removeFirst().run()

        assertEquals(InstallResult.CANCELLED, result)
        assertNull(store.ready(ID))
    }

    @Test
    fun replacingRemovesTheOldCopyAndAnOpenStreamStaysReadable() {
        store(single()).fetch()
        val old = store(single()).ready(ID)!!.file("words.dat").inputStream()
        served = newer
        val store = store(single(newer, version = "2"))

        assertEquals(InstallResult.INSTALLED, store.fetch())

        assertArrayEquals(newer, store.content())
        assertEquals("2", store.ready(ID)!!.version)
        assertEquals(listOf("current", "words.dat"), files())
        old.close()
    }

    @Test
    fun anImportMustCarryTheSameDigest() {
        val store = store(single())

        assertEquals(InstallResult.DIGEST_MISMATCH, store.import(ID, newer.inputStream().limited(good.size)))
        assertEquals(InstallResult.TOO_LARGE, store.import(ID, newer.inputStream()))
        assertNull(store.ready(ID))
        assertEquals(emptyList<String>(), files())
    }

    private fun InputStream.limited(count: Int): InputStream = readBytes().copyOf(count).inputStream()

    @Test
    fun aCheckedImportTakesAnyFileTheCheckAcceptsUpToTheLimit() {
        val rule = ImportRule.PASSES_CHECK
        val spec = single(rule = rule, check = { it.readText().startsWith("MODEL") }, sizeLimit = 32)
        val store = store(spec)

        assertEquals(InstallResult.INSTALLED, store.import(ID, "MODEL mine, bigger than listed".byteInputStream()))
        assertEquals(InstallResult.INVALID, store.import(ID, "nonsense".byteInputStream()))
        assertEquals(InstallResult.TOO_LARGE, store.import(ID, ("MODEL " + "x".repeat(64)).byteInputStream()))

        assertEquals("MODEL mine, bigger than listed", String(store.content()))
    }

    @Test
    fun aDownloadThatFailsTheCheckIsNotInstalled() {
        val store = store(single(check = { false }))

        assertEquals(InstallResult.INVALID, store.fetch())
        assertNull(store.ready(ID))
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun anArchiveIsUnpackedToTheListedNames() {
        val archive = zip("pack/COPYING" to "TERMS".toByteArray(), "pack/a.model" to good, "pack/readme" to newer)
        served = archive
        val store = store(zipSpec(archive))

        assertEquals(InstallResult.INSTALLED, store.fetch())

        assertArrayEquals(good, store.content("model"))
        assertEquals("TERMS", String(store.content("COPYING")))
        assertEquals("TERMS", store.licenceText(ID))
        assertEquals(listOf("COPYING", "current", "model"), files())
    }

    @Test
    fun anArchiveWithoutTheRequiredMemberIsRefused() {
        val archive = zip("pack/COPYING" to "TERMS".toByteArray())
        served = archive

        assertEquals(InstallResult.INVALID, store(zipSpec(archive)).fetch())
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun aMemberThatUnpacksPastTheLimitIsRefusedAndLeavesNothing() {
        val archive = zip("pack/a.model" to ByteArray(4096))
        served = archive

        assertEquals(InstallResult.TOO_LARGE, store(zipSpec(archive, sizeLimit = 1024)).fetch())
        assertEquals(emptyList<String>(), files())
    }

    @Test
    fun entryNamesCannotEscapeTheDirectory() {
        val archive = zip("../../evil.model" to good)
        served = archive

        assertEquals(InstallResult.INSTALLED, store(zipSpec(archive)).fetch())
        assertEquals(listOf("current", "model"), files())
        assertEquals(listOf("resources"), folder.root.list()!!.toList())
    }

    @Test
    fun aBareFileImportFillsTheRequiredMemberAndDropsTheOldLicence() {
        val archive = zip("pack/COPYING" to "TERMS".toByteArray(), "pack/a.model" to good)
        served = archive
        val store = store(zipSpec(archive, ImportRule.PASSES_CHECK))
        store.fetch()

        assertEquals(InstallResult.INSTALLED, store.import(ID, newer.inputStream()))

        assertArrayEquals(newer, store.content("model"))
        assertNull(store.licenceText(ID))
        assertEquals(listOf("current", "model"), files())
    }

    @Test
    fun deleteRemovesEveryFileAndTellsListeners() {
        val store = store(single())
        store.fetch()
        var told = 0
        store.observe(ID) { told++ }

        store.delete(ID)

        assertNull(store.ready(ID))
        assertEquals(emptyList<String>(), files())
        assertEquals(1, told)
    }

    @Test
    fun leftoversOfAKilledProcessAreNeverReadyAndGoAwayOnTheNextInstall() {
        store(single()).fetch()
        val orphan = File(root, "$ID/staging-dead/words.dat")
        orphan.parentFile!!.mkdirs()
        orphan.writeText("half")
        val store = store(single())

        assertArrayEquals(good, store.content())
        store.fetch()

        assertTrue(!orphan.exists())
        assertEquals(listOf("current", "words.dat"), files())
    }

    @Test
    fun aMissingFileMeansNotInstalled() {
        val store = store(single())
        store.fetch()

        store.ready(ID)!!.file("words.dat").delete()

        assertNull(store.ready(ID))
        assertEquals(ResourceState.Absent, store.state(ID))
    }

    @Test
    fun englishPhrasesAreInstalledOnlyAsThePinnedBuild() {
        val spec = resourceCatalog.single { it.id == ENGLISH_PHRASES }

        assertEquals(listOf(ENGLISH_PHRASES_FILE), spec.requiredFiles)
        assertEquals("english_phrases.msd", ENGLISH_PHRASES_FILE)
        assertEquals(ImportRule.MATCHES_DIGEST, spec.importRule)
        assertEquals(DATA_RELEASE + "english_phrases.msd", spec.url)
    }

    @Test
    fun theLanguageModelIsDownloadedFromItsPinnedRelease() {
        val spec = resourceCatalog.single { it.id == LANGUAGE_MODEL }

        assertEquals(ImportRule.MATCHES_DIGEST, spec.importRule)
        assertEquals(
            "https://github.com/metasequoiaime/chinese-ime-lm/releases/download/language-model-libime-20260629/sc.lm",
            spec.url
        )
    }

    @Test
    fun professionalPacksAreImportedOnlyAsThePinnedBuilds() {
        val ids = listOf(PACK_DISCIPLINES, PACK_WORKS, PACK_PLACES_BRANDS, PACK_NAMES)

        for (spec in ids.map { id -> resourceCatalog.single { it.id == id } }) {
            assertEquals(spec.id, listOf("${spec.id}.msd"), spec.requiredFiles)
            assertEquals(spec.id, ImportRule.MATCHES_DIGEST, spec.importRule)
            assertNull(spec.id, spec.url)
        }
    }

    @Test
    fun theJapaneseDictionaryAndLatinHandwritingComeFromTheDataRelease() {
        val published = listOf(JAPANESE_DICTIONARY to "japanese.dat", HANDWRITING_ENGLISH to "model")

        for ((id, file) in published) {
            assertEquals(id, DATA_RELEASE + file, resourceCatalog.single { it.id == id }.url)
        }
    }

    @Test
    fun everyCatalogEntryIsCompleteAndUniquelyNamed() {
        val ids = resourceCatalog.map { it.id }

        assertEquals(ids.distinct(), ids)
        for (spec in resourceCatalog) {
            assertTrue(spec.id, spec.sha256.matches(Regex("[0-9a-f]{64}")))
            assertTrue(spec.id, spec.bytes > 0 && spec.bytes <= spec.sizeLimit)
            val texts = listOf(spec.name, spec.purpose, spec.licence, spec.attribution)
            assertTrue(spec.id, texts.all { it != 0 })
            assertTrue(spec.id, spec.version.isNotBlank())
            assertTrue(spec.id, spec.url?.startsWith("https://") != false)
        }
    }

    @Test
    fun aReadThatFailedIsNotRememberedAsADamagedFile() {
        val file = File(folder.root, "model").apply { mkdirs() }
        val length = file.length().toInt()
        val modified = file.lastModified()
        val content = ByteArray(length) { 7 }
        val resources = store(single(content))
        assertEquals(false, resources.verify(ID, file))

        file.delete()
        file.writeBytes(content)
        file.setLastModified(modified)

        assertEquals(length.toLong(), file.length())
        assertEquals(true, resources.verify(ID, file))
    }
}

package app.msime.android.services.sync

import app.msime.android.data.backup.ModelCounts
import app.msime.android.resources.FetchResult
import app.msime.android.resources.ImportRule
import app.msime.android.resources.OptionalResources
import app.msime.android.resources.ResourceFetcher
import app.msime.android.resources.ResourceSpec
import app.msime.android.resources.Unpack
import app.msime.android.resources.ZipMember
import app.msime.android.services.ModelBackup
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executor
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val ID = "handwriting"
private const val SELF = "a1b2c3d4e5f60718293a4b5c6d7e8f90"
private const val OFFICIAL = "strokes official"
private const val MINE = "strokes mine"
private const val NEWER = "strokes mine again"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ModelOriginTest {
    private val remote = MemoryStore()
    private val direct = Executor { it.run() }
    private val archive = zipped(OFFICIAL)
    private val spec = ResourceSpec(
        ID, 0, 0, "1", "https://example.invalid/$ID", archive.size.toLong(),
        MessageDigest.getInstance("SHA-256").digest(archive).joinToString("") { "%02x".format(it) }, 0, 0,
        Unpack.Zip(listOf(ZipMember(".model", "model", true))), ImportRule.PASSES_CHECK,
        { it.readText().startsWith("strokes") }
    )

    private fun zipped(text: String): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use {
            it.putNextEntry(ZipEntry("a.model").apply { time = 0 })
            it.write(text.toByteArray())
        }
        return bytes.toByteArray()
    }

    private fun store(root: File = scratch()) = OptionalResources(
        root,
        listOf(spec),
        ResourceFetcher { _, target, _, _ ->
            target.writeBytes(archive)
            FetchResult.DONE
        },
        { false },
        direct,
        direct
    )

    private fun sync(resources: OptionalResources) =
        ModelSync(remote.store, ModelBackup(resources), scratch(), { false }) { Long.MAX_VALUE }

    private fun upload(resources: OptionalResources) = sync(resources).upload(SELF) { true }

    private fun OptionalResources.importOwn(text: String) = import(ID, zipped(text).inputStream())

    private fun OptionalResources.downloadOfficial() = download(ID, true) {}

    private fun OptionalResources.text() = ready(ID)?.file("model")?.readText()

    private fun stored() = remote.files.values.map { bytes ->
        ZipInputStream(bytes.inputStream()).use {
            it.nextEntry
            String(it.readBytes())
        }
    }.sorted()

    private fun restoredOnAnEmptyPhone(): String? {
        val empty = store()
        assertEquals(ModelCounts(), sync(empty).restore(SELF))
        return empty.text()
    }

    @Test
    fun anOfficialDownloadAfterAnImportKeepsTheImportedCopy() {
        val phone = store()
        phone.importOwn(MINE)
        upload(phone)
        phone.downloadOfficial()

        assertEquals(0, upload(phone))

        assertEquals(listOf(MINE, OFFICIAL), stored())
    }

    @Test
    fun anOfficialDownloadAfterTheImportWasDeletedKeepsTheImportedCopy() {
        val phone = store()
        phone.importOwn(MINE)
        upload(phone)
        phone.delete(ID)
        upload(phone)
        phone.downloadOfficial()
        upload(phone)
        assertEquals(listOf(MINE, OFFICIAL), stored())
        phone.delete(ID)

        assertEquals(0, upload(phone))

        assertEquals(listOf(MINE), stored())
    }

    @Test
    fun replacingABrokenImportWithTheOfficialOneKeepsTheImportedCopy() {
        val phone = store()
        phone.importOwn(MINE)
        upload(phone)
        phone.ready(ID)!!.file("model").writeText("garbage")
        assertEquals(1, upload(phone))
        phone.downloadOfficial()

        upload(phone)

        assertEquals(listOf(MINE, OFFICIAL), stored())
    }

    @Test
    fun onlyAnotherImportReplacesTheImportedCopyAndOfficialOnesAreLeftAlone() {
        val phone = store()
        phone.importOwn(MINE)
        upload(phone)
        phone.downloadOfficial()
        upload(phone)
        phone.importOwn(NEWER)

        assertEquals(0, upload(phone))

        assertEquals(listOf(NEWER, OFFICIAL).sorted(), stored())
    }

    private fun bothStored() {
        val phone = store()
        phone.downloadOfficial()
        upload(phone)
        phone.importOwn(MINE)
        upload(phone)
    }

    @Test
    fun aRestoreTakesTheImportedCopyFirst() {
        bothStored()

        assertEquals(MINE, restoredOnAnEmptyPhone())
    }

    @Test
    fun aRestoreFallsBackToTheOfficialCopyAndThatDoesNotReplaceTheImportedOne() {
        bothStored()
        val own = remote.files.entries.single { entry ->
            ZipInputStream(entry.value.inputStream()).use {
                it.nextEntry
                String(it.readBytes()) == MINE
            }
        }
        val good = own.value.copyOf()
        remote.files[own.key] = ByteArray(good.size)
        val phone = store()
        assertEquals(ModelCounts(), sync(phone).restore(SELF))
        assertEquals(OFFICIAL, phone.text())
        remote.files[own.key] = good

        upload(phone)

        assertEquals(listOf(MINE, OFFICIAL), stored())
    }

    private fun corrupt(source: String) {
        val key = remote.files.keys.single { ".$source." in it }
        val original = checkNotNull(remote.files[key])
        val changed = ByteArrayOutputStream()
        ZipInputStream(original.inputStream()).use { input ->
            val name = input.nextEntry.name
            ZipOutputStream(changed).use {
                it.putNextEntry(ZipEntry(name))
                it.write("strokes mXne".toByteArray())
            }
        }
        assertEquals(original.size, changed.size())
        remote.files[key] = changed.toByteArray()
    }

    @Test
    fun aCopyWhoseContentNoLongerMatchesItsNameIsPassedOverForTheOfficialOne() {
        bothStored()
        corrupt("own")
        val phone = store()

        assertEquals(ModelCounts(), sync(phone).restore(SELF))

        assertEquals(OFFICIAL, phone.text())
    }

    @Test
    fun theOnlyCopyIsNotInstalledWhenItsContentNoLongerMatchesItsName() {
        val source = store()
        source.importOwn(MINE)
        upload(source)
        corrupt("own")
        val phone = store()

        assertEquals(ModelCounts(failed = 1), sync(phone).restore(SELF))

        assertEquals(null, phone.text())
    }

    @Test
    fun aCopyRestoredFromTheServerDoesNotReplaceAnotherImportedOne() {
        val other = store()
        other.importOwn(MINE)
        upload(other)
        val phone = store()
        sync(phone).restore(SELF)
        val before = store()
        before.importOwn(NEWER)
        remote.files.clear()
        upload(before)

        upload(phone)

        assertEquals(listOf(MINE, NEWER).sorted(), stored())
    }
}

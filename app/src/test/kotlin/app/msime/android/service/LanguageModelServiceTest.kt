package app.msime.android.service

import android.os.Looper
import app.msime.android.engine.Departure
import app.msime.android.engine.leave
import app.msime.android.ime.TINY_LANGUAGE_MODEL
import app.msime.android.resources.FetchResult
import app.msime.android.resources.LANGUAGE_MODEL
import app.msime.android.resources.OptionalResources
import app.msime.android.resources.ResourceFetcher
import app.msime.android.resources.ResourceSpec
import app.msime.android.resources.providedResources
import app.msime.android.resources.resourceCatalog
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.Executor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val WITHOUT = "他是一个很好的人"
private const val WITH = "它是一个很好的人"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LanguageModelServiceTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val model = Base64.getDecoder().decode(TINY_LANGUAGE_MODEL)
    private val shared = Class.forName("app.msime.android.resources.AppResourcesKt")
        .getDeclaredField("shared")
        .also { it.isAccessible = true }
    private lateinit var resources: OptionalResources

    @Before
    fun substituteResources() {
        val digest = MessageDigest.getInstance("SHA-256").digest(model).joinToString("") { "%02x".format(it) }
        val listed = resourceCatalog.first { it.id == LANGUAGE_MODEL }
        val spec = ResourceSpec(
            id = listed.id,
            name = listed.name,
            purpose = listed.purpose,
            version = listed.version,
            url = listed.url,
            bytes = model.size.toLong(),
            sha256 = digest,
            licence = listed.licence,
            attribution = listed.attribution,
            unpack = listed.unpack
        )
        val fetcher = ResourceFetcher { _, _, _, _ -> FetchResult.FAILED }
        resources = OptionalResources(
            folder.newFolder("resources"),
            (resourceCatalog + providedResources()).map { if (it.id == LANGUAGE_MODEL) spec else it },
            fetcher,
            { false },
            application.mainExecutor,
            Executor { it.run() }
        )
        shared.set(null, resources)
    }

    @After
    fun restoreResources() {
        shared.set(null, null)
    }

    private fun ServiceHarness.sentence(): String? {
        engine.leave(Departure.CANCELLED)
        type("tashiyigehenhaoderen")
        return engine.candidates().firstOrNull { it.source == "sentence" }?.text
    }

    private fun ServiceHarness.sentenceSettlingOn(expected: String): String? {
        var found = sentence()
        var waited = 0
        while (found != expected && waited++ < 200) {
            Thread.sleep(20)
            shadowOf(Looper.getMainLooper()).idle()
            found = sentence()
        }
        return found
    }

    @Test
    fun theKeyboardFollowsTheModelBeingInstalledAndDeleted() {
        val harness = ServiceHarness()
        assertEquals(WITHOUT, harness.sentence())

        resources.import(LANGUAGE_MODEL, model.inputStream())
        assertEquals(WITH, harness.sentenceSettlingOn(WITH))

        resources.delete(LANGUAGE_MODEL)
        assertEquals(WITHOUT, harness.sentenceSettlingOn(WITHOUT))
    }

    @Test
    fun aKeyboardStartedWithTheModelInstalledLoadsIt() {
        resources.import(LANGUAGE_MODEL, model.inputStream())
        assertEquals(WITH, ServiceHarness().sentenceSettlingOn(WITH))
    }
}

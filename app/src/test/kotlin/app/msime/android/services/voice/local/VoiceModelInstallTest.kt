package app.msime.android.services.voice.local

import app.msime.android.resources.FetchResult
import app.msime.android.resources.InstallResult
import app.msime.android.resources.ResourceFetcher
import app.msime.android.resources.SPEECH_DETECTOR
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class VoiceModelInstallTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val queued = ArrayDeque<Runnable>()
    private var network = FetchResult.DONE
    private var metered = false
    private val fetched = mutableListOf<String>()
    private val results = mutableListOf<InstallResult>()

    private val fetcher = ResourceFetcher { url, target, cancellation, progress ->
        fetched.add(url)
        if (cancellation.cancelled) return@ResourceFetcher FetchResult.CANCELLED
        if (network == FetchResult.DONE) {
            val bytes = FakeSpeechCatalog.content(url)
            target.writeBytes(bytes)
            progress(bytes.size.toLong())
        }
        network
    }

    private val resources by lazy {
        FakeSpeechCatalog.resources(folder.newFolder("r"), fetcher, { metered }, Executor { queued.add(it) })
    }
    private val install by lazy { VoiceModelInstall(resources) }

    private fun size(id: String) = FakeSpeechCatalog.content(FakeSpeechCatalog.url(id)).size.toLong()

    private fun drain() {
        while (queued.isNotEmpty()) queued.removeFirst().run()
    }

    private val both get() = size(LocalAsrModel.OFFLINE.id) + size(SPEECH_DETECTOR)

    @Test
    fun aSentenceModelIsMissingUntilItAndTheDetectorAreBothIn() {
        assertEquals(VoiceModelState.Missing(both, null), install.state(LocalAsrModel.OFFLINE))

        install.start(LocalAsrModel.OFFLINE, meteredAllowed = false) { results.add(it) }
        drain()

        assertEquals(VoiceModelState.Ready, install.state(LocalAsrModel.OFFLINE))
        assertEquals(listOf(InstallResult.INSTALLED), results)
        assertEquals(2, fetched.size)
    }

    @Test
    fun aStreamingModelIsReadyWithoutTheDetectorButStillFetchesIt() {
        install.start(LocalAsrModel.STREAMING, meteredAllowed = false) { results.add(it) }
        drain()
        assertEquals(2, fetched.size)

        resources.delete(SPEECH_DETECTOR)
        assertEquals(VoiceModelState.Ready, install.state(LocalAsrModel.STREAMING))
        assertEquals(
            VoiceModelState.Missing(size(LocalAsrModel.OFFLINE.id) + size(SPEECH_DETECTOR), null),
            install.state(LocalAsrModel.OFFLINE)
        )
    }

    @Test
    fun anInstalledDetectorIsNotCountedOrFetchedAgain() {
        install.start(LocalAsrModel.STREAMING, meteredAllowed = false) {}
        drain()
        fetched.clear()

        assertEquals(
            VoiceModelState.Missing(size(LocalAsrModel.OFFLINE.id), null),
            install.state(LocalAsrModel.OFFLINE)
        )
        install.start(LocalAsrModel.OFFLINE, meteredAllowed = false) {}
        drain()

        assertEquals(listOf(FakeSpeechCatalog.url(LocalAsrModel.OFFLINE.id)), fetched)
    }

    @Test
    fun progressCoversBothFilesFromTheStart() {
        install.start(LocalAsrModel.OFFLINE, meteredAllowed = false) {}

        assertEquals(VoiceModelState.Downloading(0, both), install.state(LocalAsrModel.OFFLINE))
        queued.removeFirst().run()

        assertEquals(
            VoiceModelState.Downloading(size(LocalAsrModel.OFFLINE.id), both),
            install.state(LocalAsrModel.OFFLINE)
        )
    }

    @Test
    fun aFailureIsKeptForThatModelAndRetryingSucceeds() {
        network = FetchResult.FAILED
        install.start(LocalAsrModel.OFFLINE, meteredAllowed = false) { results.add(it) }
        drain()

        assertEquals(VoiceModelState.Missing(both, InstallResult.NETWORK), install.state(LocalAsrModel.OFFLINE))
        assertEquals(listOf(InstallResult.NETWORK), results)
        val other = install.state(LocalAsrModel.STREAMING) as VoiceModelState.Missing
        assertNull(other.failure)

        network = FetchResult.DONE
        install.start(LocalAsrModel.OFFLINE, meteredAllowed = false) { results.add(it) }
        drain()

        assertEquals(VoiceModelState.Ready, install.state(LocalAsrModel.OFFLINE))
    }

    @Test
    fun cancellingStopsBeforeTheSecondFileAndLeavesNoFailure() {
        install.start(LocalAsrModel.OFFLINE, meteredAllowed = false) { results.add(it) }
        queued.removeFirst().run()

        install.cancel()
        drain()

        assertEquals(VoiceModelState.Missing(size(SPEECH_DETECTOR), null), install.state(LocalAsrModel.OFFLINE))
        assertEquals(1, fetched.size)
    }

    @Test
    fun aMeteredNetworkFetchesNothingUntilItIsAllowed() {
        metered = true
        install.start(LocalAsrModel.OFFLINE, meteredAllowed = false) { results.add(it) }
        drain()

        assertEquals(listOf(InstallResult.NEEDS_METERED_CONSENT), results)
        assertEquals(VoiceModelState.Missing(both, null), install.state(LocalAsrModel.OFFLINE))
        assertEquals(0, fetched.size)

        install.start(LocalAsrModel.OFFLINE, meteredAllowed = true) { results.add(it) }
        drain()

        assertEquals(VoiceModelState.Ready, install.state(LocalAsrModel.OFFLINE))
    }
}

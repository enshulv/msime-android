package app.msime.android.services.voice.local

import app.msime.android.R
import app.msime.android.resources.OptionalResources
import app.msime.android.resources.ResourceFetcher
import app.msime.android.resources.ResourceSpec
import app.msime.android.resources.SPEECH_DETECTOR
import app.msime.android.resources.Unpack
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executor

object FakeSpeechCatalog {
    private val ids = LocalAsrModel.values().map { it.id } + SPEECH_DETECTOR

    fun url(id: String) = "https://example.invalid/$id"

    fun content(url: String): ByteArray = url.toByteArray()

    private fun spec(id: String) = ResourceSpec(
        id = id,
        name = R.string.resource_speech_streaming,
        purpose = R.string.resource_speech_streaming_purpose,
        version = "1",
        url = url(id),
        bytes = content(url(id)).size.toLong(),
        sha256 = MessageDigest.getInstance("SHA-256").digest(content(url(id))).joinToString("") { "%02x".format(it) },
        licence = R.string.licence_apache,
        attribution = R.string.resource_xasr_credit,
        unpack = Unpack.Single("model")
    )

    fun resources(
        root: File,
        fetcher: ResourceFetcher,
        metered: () -> Boolean = { false },
        worker: Executor = Executor { it.run() }
    ) = OptionalResources(root, ids.map(::spec), fetcher, metered, Executor { it.run() }, worker)
}

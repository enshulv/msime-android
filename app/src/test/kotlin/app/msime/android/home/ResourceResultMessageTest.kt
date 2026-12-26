package app.msime.android.home

import app.msime.android.net.FakeServer
import app.msime.android.net.Harness
import app.msime.android.net.NetRequest
import app.msime.android.resources.InstallResult
import app.msime.android.resources.OptionalResources
import app.msime.android.resources.ResourceSpec
import app.msime.android.resources.Unpack
import app.msime.android.resources.netResourceFetcher
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ResourceResultMessageTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val direct = Executor { it.run() }

    private fun shownAfterDownloading(declared: Long, body: String): String {
        val result = FakeServer {
            it.head(200, listOf("Content-Length: $declared"))
            it.write(body)
        }.use { server ->
            val spec = ResourceSpec(
                "words", 0, 0, "1", "${server.url}/words.dat", 4, "0".repeat(64), 0, 0, Unpack.Single("words.dat")
            )
            val store = OptionalResources(
                folder.newFolder(),
                listOf(spec),
                netResourceFetcher(Harness().client),
                { false },
                direct,
                direct,
                { Long.MAX_VALUE }
            )
            var result: InstallResult? = null
            store.download("words", false) { result = it }
            result!!
        }
        return RuntimeEnvironment.getApplication().getString(resultMessage(result))
    }

    private fun both() = listOf(
        shownAfterDownloading(NetRequest.DOWNLOAD_LIMIT + 1, ""),
        shownAfterDownloading(10, "x".repeat(10))
    )

    @Test
    @Config(qualifiers = "zh-rCN")
    fun aDownloadStoppedForItsSizeSaysSoInChinese() {
        assertEquals(List(2) { "文件比预期大，已停止下载" }, both())
    }

    @Test
    @Config(qualifiers = "en")
    fun aDownloadStoppedForItsSizeSaysSoInEnglish() {
        assertEquals(List(2) { "The file is larger than expected, the download was stopped" }, both())
    }
}

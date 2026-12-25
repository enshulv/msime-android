package app.msime.android.services.update

import app.msime.android.net.FailureKind
import app.msime.android.net.NetResult
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReleaseCheckTest {
    private val page = "https://github.com/metasequoiaime/msime-android/releases/tag/"

    private fun release(tag: String, url: String = page + tag): NetResult =
        NetResult.Success(200, emptyMap(), """{"tag_name":"$tag","html_url":"$url"}""".toByteArray())

    private fun judge(current: String, result: NetResult) = ReleaseCheck.judge(current, result)

    @Test
    fun aHigherTagIsOfferedWithItsPage() {
        assertEquals(UpdateOutcome.Available("0.2.0", page + "v0.2.0"), judge("0.1.0", release("v0.2.0")))
        assertEquals(UpdateOutcome.Available("0.10.0", page + "v0.10.0"), judge("0.9.0", release("v0.10.0")))
    }

    @Test
    fun anEqualOlderOrSuffixedTagIsNothingNew() {
        assertEquals(UpdateOutcome.Current, judge("0.2.0", release("v0.2")))
        assertEquals(UpdateOutcome.Current, judge("0.2.0", release("v0.1.9")))
        assertEquals(UpdateOutcome.Current, judge("0.1.0", release("v0.2.0-nightly.1")))
    }

    @Test
    fun aPageThatIsNotThatReleaseOfThisRepositoryFails() {
        val wrong = listOf("https://example.com/releases/tag/v0.2.0", page + "v0.3.0", page + "v0.2.0/extra")
        for (url in wrong) assertEquals(url, UpdateOutcome.Failed, judge("0.1.0", release("v0.2.0", url)))
    }

    @Test
    fun anUnreadableResponseFails() {
        val bodies = listOf("", "[]", "{}", """{"tag_name":"latest","html_url":"${page}latest"}""", "not json")
        for (body in bodies) {
            val result = NetResult.Success(200, emptyMap(), body.toByteArray())
            assertEquals(body, UpdateOutcome.Failed, judge("0.1.0", result))
        }
    }

    @Test
    fun theStatusDecidesTheFailureMessage() {
        fun rejected(status: Int) = NetResult.Failure(FailureKind.REJECTED, status)
        assertEquals(UpdateOutcome.NoRelease, judge("0.1.0", rejected(404)))
        assertEquals(UpdateOutcome.RateLimited, judge("0.1.0", rejected(403)))
        assertEquals(UpdateOutcome.RateLimited, judge("0.1.0", rejected(429)))
        assertEquals(UpdateOutcome.Failed, judge("0.1.0", rejected(500)))
        assertEquals(UpdateOutcome.Failed, judge("0.1.0", NetResult.Failure(FailureKind.TIMEOUT)))
    }

    @Test
    fun theRequestNamesOnlyTheApplicationAndItsVersion() {
        val request = ReleaseCheck.request("0.1.0")
        assertEquals(
            "https://api.github.com/repos/metasequoiaime/msime-android/releases/latest",
            request.endpoint.address
        )
        assertEquals(listOf("User-Agent" to "msime-android/0.1.0"), request.headers)
    }

    @Test
    fun aDevelopmentBuildIsNotChecked() {
        assertEquals(true, ReleaseCheck.isDevelopment("0.1.0-dev"))
        assertEquals(false, ReleaseCheck.isDevelopment("0.1.0"))
    }
}

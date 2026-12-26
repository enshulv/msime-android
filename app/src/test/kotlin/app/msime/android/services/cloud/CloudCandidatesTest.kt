package app.msime.android.services.cloud

import app.msime.android.net.NetFeature
import app.msime.android.net.NetTimeouts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CloudCandidatesTest {
    private val cloud = CloudCandidates()

    @Test
    fun theRequestCarriesTheTextPercentEncodedAndTheLanguage() {
        val chinese = cloud.request("ni'hao", japanese = false)
        assertEquals("GET", chinese.method)
        assertEquals(NetFeature.CLOUD, chinese.feature)
        assertEquals(NetTimeouts.CLOUD, chinese.timeouts)
        assertEquals(
            "https://inputtools.google.com/request?text=ni%27hao&itc=zh-t-i0-pinyin&num=1&ie=utf-8&oe=utf-8",
            chinese.endpoint.address
        )
        assertEquals(
            "https://inputtools.google.com/request?text=a%20b%26c%3Dd-&itc=ja-t-i0-und&num=1&ie=utf-8&oe=utf-8",
            cloud.request("a b&c=d-", japanese = true).endpoint.address
        )
    }

    @Test
    fun aDifferentBaseAddressReplacesGoogle() {
        val request = CloudCandidates("http://127.0.0.1:81/request").request("ni", japanese = false)
        assertEquals("127.0.0.1", request.endpoint.host)
    }

    @Test
    fun theFirstCandidateOfASuccessfulAnswerIsTaken() {
        assertEquals("测试云词", cloud.parse("""["SUCCESS",[["ni'hao",["测试云词","次选"]]]]"""))
    }

    @Test
    fun anythingElseIsNoResult() {
        for (body in listOf(
            """["FAILED_TO_PARSE_REQUEST_BODY"]""",
            """["SUCCESS",[]]""",
            """["SUCCESS",[["ni",[]]]]""",
            """["SUCCESS",[["ni"]]]""",
            """["SUCCESS",[["ni",[""]]]]""",
            """["SUCCESS",[["ni",[5]]]]""",
            """["SUCCESS","x"]""",
            """["OTHER",[["ni",["词"]]]]""",
            """{"a":1}""",
            "[]"
        )) {
            assertNull(body, cloud.parse(body))
        }
    }

    @Test(expected = org.json.JSONException::class)
    fun aBodyThatIsNotJsonIsReportedAsSuch() {
        cloud.parse("<html>")
    }
}

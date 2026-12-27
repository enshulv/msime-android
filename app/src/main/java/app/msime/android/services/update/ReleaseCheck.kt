package app.msime.android.services.update

import app.msime.android.net.Decoded
import app.msime.android.net.Endpoint
import app.msime.android.net.NetFeature
import app.msime.android.net.NetRequest
import app.msime.android.net.NetResult
import app.msime.android.net.NetTimeouts
import app.msime.android.net.decode
import app.msime.android.settings.boundedJson
import org.json.JSONObject

sealed interface UpdateOutcome {
    data class Available(val version: String, val page: String) : UpdateOutcome

    data object Current : UpdateOutcome

    data object NoRelease : UpdateOutcome

    data object RateLimited : UpdateOutcome

    data object Failed : UpdateOutcome
}

object ReleaseCheck {
    private const val LATEST = "https://api.github.com/repos/metasequoiaime/msime-android/releases/latest"
    private const val TAG_PAGES = "https://github.com/metasequoiaime/msime-android/releases/tag/"
    private val NUMBERS = Regex("""v?(\d{1,9}(\.\d{1,9})*)""")

    fun isDevelopment(version: String): Boolean = version.endsWith("-dev")

    fun request(version: String): NetRequest = NetRequest(
        NetFeature.UPDATE,
        "github",
        requireNotNull(Endpoint.builtIn(LATEST)),
        NetTimeouts.TEST,
        headers = listOf("User-Agent" to "msime-android/$version")
    )

    fun judge(current: String, result: NetResult): UpdateOutcome = when (result) {
        is NetResult.Success -> judgeRelease(current, result)

        is NetResult.Failure -> when (result.status) {
            404 -> UpdateOutcome.NoRelease
            403, 429 -> UpdateOutcome.RateLimited
            else -> UpdateOutcome.Failed
        }

        is NetResult.Refused, NetResult.Cancelled -> UpdateOutcome.Failed
    }

    private fun judgeRelease(current: String, response: NetResult.Success): UpdateOutcome {
        val decoded = response.decode { body ->
            val release = JSONObject(boundedJson(body))
            release.getString("tag_name") to release.getString("html_url")
        }
        if (decoded !is Decoded.Value) return UpdateOutcome.Failed
        val (tag, page) = decoded.value
        if (page != TAG_PAGES + tag) return UpdateOutcome.Failed
        if ('-' in tag) return UpdateOutcome.Current
        val remote = numbers(tag) ?: return UpdateOutcome.Failed
        val local = numbers(current.substringBefore('-')) ?: return UpdateOutcome.Failed
        return if (isHigher(remote, local)) {
            UpdateOutcome.Available(tag.removePrefix("v"), page)
        } else {
            UpdateOutcome.Current
        }
    }

    private fun numbers(version: String): List<Int>? =
        NUMBERS.matchEntire(version)?.groupValues?.get(1)?.split('.')?.map { it.toInt() }

    private fun isHigher(remote: List<Int>, local: List<Int>): Boolean {
        for (index in 0 until maxOf(remote.size, local.size)) {
            val difference = remote.getOrElse(index) { 0 }.compareTo(local.getOrElse(index) { 0 })
            if (difference != 0) return difference > 0
        }
        return false
    }
}

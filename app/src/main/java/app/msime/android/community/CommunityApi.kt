/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.community

import app.msime.android.net.Decoded
import app.msime.android.net.Endpoint
import app.msime.android.net.FailureKind
import app.msime.android.net.NetBody
import app.msime.android.net.NetFeature
import app.msime.android.net.NetRequest
import app.msime.android.net.NetResult
import app.msime.android.net.NetTimeouts
import app.msime.android.net.SecretUse
import app.msime.android.net.decode
import app.msime.android.settings.boundedJson
import app.msime.android.skin.SkinDesign
import java.net.URLEncoder
import org.json.JSONObject

private const val SKINS = "/v1/community/skins"
private const val RESOURCES = "/v1/community/resources"
private const val LONGEST_SEARCH_BYTES = 128
private const val FURTHEST_SKIN = 100_000
private const val FURTHEST_RESOURCE = 1_000_000
private const val RESOURCE_PAGE_LIMIT = 16L shl 20
private const val MOST_ELEMENTS = 100_000

internal fun communityRequest(
    base: String,
    version: String,
    path: String,
    method: String = "GET",
    body: NetBody? = null,
    secrets: SecretUse? = null,
    responseLimit: Long? = null
) = NetRequest(
    feature = NetFeature.COMMUNITY,
    provider = "msime",
    endpoint = requireNotNull(Endpoint.builtIn(base + path)),
    timeouts = NetTimeouts.COMMUNITY,
    method = method,
    headers = listOf("Accept" to "application/json", "User-Agent" to "msime-android/$version"),
    body = body,
    secrets = secrets,
    responseLimit = responseLimit
)

class CommunityApi(
    private val base: String,
    private val version: String,
    private val send: (NetRequest) -> NetResult,
    private val account: DeviceAccount,
    private val design: (JSONObject) -> SkinDesign? = { SkinDesign.fromCommunity(it) }
) {
    fun skins(search: Search, offset: Int): Answer<Page<SkinWork>> {
        if (offset > FURTHEST_SKIN) return Answer.Got(Page(emptyList(), 0, false))
        val category = search.category?.let { "&category=${it.id}" }.orEmpty()
        val path = "$SKINS?offset=$offset${searched(search)}&include=category$category"
        return fetch(path) { reply -> pageOf(reply, "skins") { skinWork(it, design) } }
    }

    fun resources(kind: ResourceKind, search: Search, offset: Int): Answer<Page<ResourceWork>> {
        if (offset > FURTHEST_RESOURCE) return Answer.Got(Page(emptyList(), 0, false))
        val path = "$RESOURCES?kind=${kind.id}&offset=$offset${searched(search)}"
        return fetch(path, RESOURCE_PAGE_LIMIT) { reply -> pageOf(reply, "items") { resourceWork(it, kind) } }
    }

    fun skin(id: String): Answer<SkinWork> {
        val known = workId(id) ?: return Answer.Failed(CommunityError.GONE)
        return fetch("$SKINS/$known?include=category") { skinWork(it, design) }
    }

    fun downloadSkin(id: String): Answer<SkinDesign> {
        val known = workId(id) ?: return Answer.Failed(CommunityError.GONE)
        val counted = account.send { bearer ->
            communityRequest(base, version, "$SKINS/$known/download", method = "POST", secrets = bearer)
        }
        if (counted is NetResult.Refused) return Answer.Failed(CommunityError.NOT_ALLOWED)
        val downloaded = answer(counted) { reply -> reply.optJSONObject("design")?.let(design) }
        if (downloaded is Answer.Got) return downloaded
        return when (val shown = skin(known)) {
            is Answer.Got -> Answer.Got(shown.value.design)
            is Answer.Failed -> shown
        }
    }

    private fun searched(search: Search): String {
        var words = search.words.trim()
        while (words.toByteArray().size > LONGEST_SEARCH_BYTES) {
            words = words.substring(0, words.offsetByCodePoints(words.length, -1))
        }
        if (words.isEmpty()) return ""
        return "&q=" + URLEncoder.encode(words, "UTF-8").replace("+", "%20")
    }

    private fun <T : Any> fetch(path: String, limit: Long? = null, parse: (JSONObject) -> T?): Answer<T> =
        answer(send(communityRequest(base, version, path, responseLimit = limit)), parse)

    private fun <T : Any> answer(result: NetResult, parse: (JSONObject) -> T?): Answer<T> = when (result) {
        is NetResult.Success -> when (
            val decoded = result.decode {
                parse(JSONObject(boundedJson(it, MOST_ELEMENTS)))
            }
        ) {
            is Decoded.Value -> Answer.Got(decoded.value)
            is Decoded.Failed -> Answer.Failed(CommunityError.BAD_RESPONSE)
        }

        is NetResult.Failure -> Answer.Failed(errorOf(result))

        is NetResult.Refused -> Answer.Failed(CommunityError.NOT_ALLOWED)

        NetResult.Cancelled -> Answer.Failed(CommunityError.OFFLINE)
    }

    private fun errorOf(failure: NetResult.Failure): CommunityError = when (failure.kind) {
        FailureKind.UNREACHABLE, FailureKind.TIMEOUT -> CommunityError.OFFLINE

        FailureKind.TOO_LARGE, FailureKind.NOT_JSON, FailureKind.NO_CONTENT -> CommunityError.BAD_RESPONSE

        FailureKind.CREDENTIAL_ORIGIN, FailureKind.CREDENTIAL_MISSING -> CommunityError.SERVER

        FailureKind.REJECTED -> when (failure.status) {
            404 -> CommunityError.GONE
            429 -> CommunityError.RATE_LIMITED
            else -> CommunityError.SERVER
        }
    }
}

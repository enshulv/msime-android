/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.community

import app.msime.android.credentials.CredentialEditor
import app.msime.android.credentials.CredentialStatus
import app.msime.android.net.Attachment
import app.msime.android.net.FailureKind
import app.msime.android.net.NetBody
import app.msime.android.net.NetRequest
import app.msime.android.net.NetResult
import app.msime.android.net.SecretUse
import app.msime.android.net.save
import app.msime.android.settings.boundedJson
import java.security.SecureRandom
import org.json.JSONObject

private const val SUBJECT = "community.anonymous_subject"
private const val SECRET = "community.anonymous_secret"
private const val ACCESS = "community.access_token"
private const val REFRESH = "community.refresh_token"
private const val ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789"
private val TOKEN = Regex("[!-~]{1,4096}")

class DeviceAccount(
    private val base: String,
    private val version: String,
    private val credentials: CredentialEditor,
    private val transport: (NetRequest) -> NetResult,
    private val random: SecureRandom = SecureRandom()
) {
    fun exists(): Boolean = filled(SUBJECT) && filled(SECRET)

    @Synchronized
    fun send(request: (SecretUse) -> NetRequest): NetResult {
        if (!filled(ACCESS)) signIn()?.let { return it }
        val first = transport(request(bearer()))
        if (first !is NetResult.Failure || first.status != 401) return first
        renew()?.let { return it }
        return transport(request(bearer()))
    }

    @Synchronized
    fun forget() {
        listOf(SUBJECT, SECRET, ACCESS, REFRESH).forEach(credentials::clear)
    }

    private fun bearer() = SecretUse(listOf(ACCESS)) { (token) ->
        token?.let { Attachment(listOf("Authorization" to "Bearer $it")) }
    }

    private fun renew(): NetResult? {
        credentials.clear(ACCESS)
        if (!filled(REFRESH)) return signIn()
        val result = post("/v1/auth/refresh", REFRESH) { JSONObject().put("refresh_token", it) }
        if (result is NetResult.Failure && result.kind == FailureKind.REJECTED) return signIn()
        return keep(result)
    }

    private fun signIn(): NetResult? {
        val created = !exists()
        if (created && !create()) return NetResult.Failure(FailureKind.CREDENTIAL_MISSING)
        val opened = post("/v1/auth/challenges", SUBJECT) {
            JSONObject().put("provider", "anonymous").put("target", it).put("purpose", "login")
        }
        if (opened is NetResult.Refused && created) forget()
        if (opened !is NetResult.Success) return opened
        val challenge = field(opened, "challenge_id") ?: return NetResult.Failure(FailureKind.NO_CONTENT)
        return keep(
            post("/v1/auth/login", SECRET) { JSONObject().put("challenge_id", challenge).put("credential", it) }
        )
    }

    private fun create(): Boolean =
        credentials.save(SUBJECT, "msime-" + draw(16), base) && credentials.save(SECRET, draw(48), base)

    private fun draw(length: Int): String = String(CharArray(length) { ALPHABET[random.nextInt(ALPHABET.length)] })

    private fun post(path: String, secret: String, body: (String) -> JSONObject): NetResult {
        val use = SecretUse(listOf(secret)) { (value) ->
            value?.let { Attachment(body = NetBody.Bytes(body(it).toString().toByteArray(), "application/json")) }
        }
        return transport(communityRequest(base, version, path, method = "POST", secrets = use))
    }

    private fun keep(result: NetResult): NetResult? {
        if (result !is NetResult.Success) return result
        val access = field(result, "access_token")
        val refresh = field(result, "refresh_token")
        if (access == null || refresh == null) return NetResult.Failure(FailureKind.NO_CONTENT)
        val kept = credentials.save(REFRESH, refresh, base) && credentials.save(ACCESS, access, base)
        return if (kept) null else NetResult.Failure(FailureKind.CREDENTIAL_MISSING)
    }

    private fun field(result: NetResult.Success, name: String): String? = try {
        (JSONObject(boundedJson(String(result.body, Charsets.UTF_8))).opt(name) as? String)?.takeIf(TOKEN::matches)
    } catch (e: org.json.JSONException) {
        null
    }

    private fun filled(id: String): Boolean = credentials.status(id) is CredentialStatus.Filled
}

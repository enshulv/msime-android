package app.msime.android.services.sync

import app.msime.android.net.Attachment
import app.msime.android.net.Endpoint
import app.msime.android.net.NetBody
import app.msime.android.net.NetFeature
import app.msime.android.net.NetRequest
import app.msime.android.net.NetResult
import app.msime.android.net.NetTimeouts
import app.msime.android.net.SecretUse
import app.msime.android.settings.SecretKeys
import java.io.File
import java.net.URI
import java.util.Base64
import org.w3c.dom.Element

internal class WebDavStore private constructor(
    private val origin: String,
    private val root: List<String>,
    private val authentication: SecretUse,
    private val send: Sender
) : RemoteStore {
    override fun list(directory: String): Remote<List<RemoteEntry>> {
        val segments = root + segmentsOf(directory)
        var result = propfind(segments, slash = true, depth = "1")
        if (result.status() in ABSENT) result = propfind(segments, slash = false, depth = "1")
        if (result.status() == NOT_FOUND) return Remote.Ok(emptyList())
        val success = result as? NetResult.Success ?: return result.toFailure()
        val tree = parseXml(success.body) ?: return Remote.Failed(success.status, "", null)
        return Remote.Ok(tree.children("response").mapNotNull { entryOf(it) })
    }

    private fun entryOf(response: Element): RemoteEntry? {
        if (response.descendants("collection").isNotEmpty()) return null
        val href = response.text("href") ?: return null
        val path = try {
            URI(href).path
        } catch (e: Exception) {
            null
        } ?: return null
        val name = path.trimEnd('/').substringAfterLast('/')
        if (name.isEmpty()) return null
        return RemoteEntry(name, response.text("getcontentlength")?.toLongOrNull() ?: 0L)
    }

    override fun download(path: String, target: File): Remote<Unit> =
        send(request("GET", url(root + segmentsOf(path)), NetTimeouts.SYNC_TRANSFER, saveTo = target)).toOutcome()

    override fun upload(path: String, source: File, proceed: () -> Boolean): Remote<Unit> {
        val segments = root + segmentsOf(path)
        for (depth in root.size until segments.size) {
            val result = send(request("MKCOL", url(segments.take(depth), slash = true), NetTimeouts.SYNC_DELETE))
            val outcome = result.toOutcome(alsoAccepted = ALREADY_EXISTS)
            if (outcome is Remote.Failed) return outcome
        }
        val body = NetBody.FromFile(source, "application/octet-stream", proceed)
        return send(request("PUT", url(segments), NetTimeouts.SYNC_TRANSFER, body = body)).toOutcome()
    }

    override fun delete(path: String): Remote<Unit> =
        send(request("DELETE", url(root + segmentsOf(path)), NetTimeouts.SYNC_DELETE))
            .toOutcome(alsoAccepted = NOT_FOUND)

    override fun test(): ConnectionStatus {
        val result = probe(root)
        if (result is NetResult.Success) return ConnectionStatus.Connected
        return when (result.status()) {
            in DENIED -> ConnectionStatus.Unauthorized
            in ABSENT -> testParent()
            else -> ConnectionStatus.Failed(result.toFailure())
        }
    }

    private fun testParent(): ConnectionStatus = if (probe(root.dropLast(1)) is NetResult.Success) {
        ConnectionStatus.WillCreate
    } else {
        ConnectionStatus.WrongAddress(null)
    }

    private fun probe(segments: List<String>): NetResult =
        propfind(segments, slash = true, depth = "0", connectionTest = true)

    private fun NetResult.status(): Int? = (this as? NetResult.Failure)?.status

    private fun propfind(
        segments: List<String>,
        slash: Boolean,
        depth: String,
        connectionTest: Boolean = false
    ): NetResult = send(
        request(
            "PROPFIND",
            url(segments, slash),
            if (connectionTest) NetTimeouts.TEST else NetTimeouts.SYNC_LIST,
            headers = listOf("Depth" to depth),
            body = NetBody.Bytes(PROPFIND_BODY.toByteArray(), "application/xml; charset=utf-8"),
            connectionTest = connectionTest
        )
    )

    private fun url(segments: List<String>, slash: Boolean = false): String =
        origin + segments.joinToString("") { "/" + percentEncode(it) } + if (slash) "/" else ""

    private fun request(
        method: String,
        url: String,
        timeouts: NetTimeouts,
        headers: List<Pair<String, String>> = emptyList(),
        body: NetBody? = null,
        saveTo: File? = null,
        connectionTest: Boolean = false
    ) = NetRequest(
        feature = NetFeature.SYNC,
        provider = "webdav",
        endpoint = requireNotNull(Endpoint.userSupplied(url)),
        timeouts = timeouts,
        method = method,
        headers = headers,
        body = body,
        responseLimit = when {
            connectionTest -> NetRequest.TEST_LIMIT
            saveTo != null -> SNAPSHOT_LIMIT
            else -> LIST_LIMIT
        },
        retryDelaysMillis = if (connectionTest) emptyList() else NetRequest.SYNC_RETRY_DELAYS,
        saveTo = saveTo,
        connectionTest = connectionTest,
        secrets = authentication
    )

    companion object {
        private const val NOT_FOUND = 404
        private const val ALREADY_EXISTS = 405
        private val ABSENT = setOf(NOT_FOUND, 409)
        private val DENIED = setOf(401, 403)
        private const val PROPFIND_BODY = "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
            "<d:propfind xmlns:d=\"DAV:\"><d:prop><d:resourcetype/><d:getcontentlength/></d:prop></d:propfind>"

        private fun segmentsOf(path: String): List<String> = path.split('/').filter { it.isNotEmpty() }

        fun create(address: String, username: String, rootName: String, send: Sender): WebDavStore? {
            val endpoint = Endpoint.userSupplied(address) ?: return null
            val uri = URI(endpoint.address.substringBefore('?').substringBefore('#'))
            val root = remoteRoot(segmentsOf(uri.path.orEmpty()), rootName)
            return WebDavStore("${uri.scheme}://${uri.rawAuthority}", root, basic(username), send)
        }

        private fun basic(username: String) = SecretUse(listOf(SecretKeys.SyncWebdavPassword.KEY)) { values ->
            val password = values.single()
            if (username.isEmpty() && password == null) {
                Attachment()
            } else {
                val encoded = Base64.getEncoder().encodeToString("$username:${password.orEmpty()}".toByteArray())
                Attachment(headers = listOf("Authorization" to "Basic $encoded"))
            }
        }
    }
}

internal fun remoteRoot(base: List<String>, name: String): List<String> =
    if (base.lastOrNull().equals(name, ignoreCase = true)) base else base + name

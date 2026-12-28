package app.msime.android.services.sync

import app.msime.android.net.Attachment
import app.msime.android.net.Endpoint
import app.msime.android.net.NetBody
import app.msime.android.net.NetFeature
import app.msime.android.net.NetRequest
import app.msime.android.net.NetResult
import app.msime.android.net.NetTimeouts
import app.msime.android.net.SecretUse
import app.msime.android.services.SecretBindings
import app.msime.android.settings.SecretKeys
import java.io.File
import java.net.URI

internal class S3Config(val endpoint: String, val bucket: String, val region: String, val pathStyle: Boolean)

internal class S3Store private constructor(
    private val scheme: String,
    private val authority: String,
    private val basePath: String,
    private val bucketPath: String,
    private val root: List<String>,
    private val region: String,
    private val send: Sender,
    private val clock: () -> Long
) : RemoteStore {
    override fun list(directory: String): Remote<List<RemoteEntry>> {
        val prefix = key(directory) + "/"
        val entries = mutableListOf<RemoteEntry>()
        var token: String? = null
        repeat(MAX_PAGES) {
            val result = listPage(prefix, token, NetTimeouts.SYNC_LIST, extra = emptyList(), connectionTest = false)
            val success = result as? NetResult.Success ?: return result.toFailure()
            val tree = parseXml(success.body) ?: return Remote.Failed(success.status, "", null)
            for (content in tree.children("Contents")) {
                val name = content.text("Key")?.removePrefix(prefix) ?: continue
                if (name.isEmpty() || '/' in name) continue
                entries.add(RemoteEntry(name, content.text("Size")?.toLongOrNull() ?: 0L))
            }
            if (tree.text("IsTruncated") != "true") return Remote.Ok(entries)
            token = tree.text("NextContinuationToken") ?: return Remote.Failed(success.status, "", null)
        }
        return Remote.Failed(null, "", null)
    }

    private fun listPage(
        prefix: String,
        token: String?,
        timeouts: NetTimeouts,
        extra: List<Pair<String, String>>,
        connectionTest: Boolean
    ): NetResult {
        val query = listOf("list-type" to "2", "delimiter" to "/", "prefix" to prefix) + extra +
            listOfNotNull(token?.let { "continuation-token" to it })
        val path = bucketPath.ifEmpty { "/" }
        return exchange("GET", path, query, timeouts, connectionTest = connectionTest)
    }

    override fun download(path: String, target: File): Remote<Unit> =
        exchange("GET", objectPath(path), timeouts = NetTimeouts.SYNC_TRANSFER, saveTo = target).toOutcome()

    override fun upload(path: String, source: File, proceed: () -> Boolean): Remote<Unit> = exchange(
        "PUT",
        objectPath(path),
        timeouts = NetTimeouts.SYNC_TRANSFER,
        body = NetBody.FromFile(source, "application/octet-stream", proceed),
        payloadHash = sha256Hex(source)
    ).toOutcome()

    override fun delete(path: String): Remote<Unit> =
        exchange("DELETE", objectPath(path), timeouts = NetTimeouts.SYNC_DELETE).toOutcome(alsoAccepted = NOT_FOUND)

    override fun test(): ConnectionStatus {
        val prefix = if (root.isEmpty()) "" else root.joinToString("/") + "/"
        val result = listPage(prefix, null, NetTimeouts.TEST, listOf("max-keys" to "1"), connectionTest = true)
        if (result is NetResult.Success) return ConnectionStatus.Connected
        val failure = result as? NetResult.Failure
        return when (failure?.status) {
            in REDIRECTS -> ConnectionStatus.WrongAddress(providerRegion(failure?.headers?.get("x-amz-bucket-region")))
            401, 403 -> ConnectionStatus.Unauthorized
            NOT_FOUND -> ConnectionStatus.WrongAddress(null)
            else -> ConnectionStatus.Failed(result.toFailure())
        }
    }

    fun address(path: String): String = url(objectPath(path), "")

    private fun key(path: String): String = (root + path.split('/').filter { it.isNotEmpty() }).joinToString("/")

    private fun objectPath(path: String): String = "$bucketPath/${key(path)}"

    private fun url(path: String, encodedQuery: String): String {
        val query = if (encodedQuery.isEmpty()) "" else "?$encodedQuery"
        return "$scheme://$authority" + S3Signer.encodePath(basePath + path) + query
    }

    private fun exchange(
        method: String,
        path: String,
        query: List<Pair<String, String>> = emptyList(),
        timeouts: NetTimeouts,
        body: NetBody? = null,
        payloadHash: String = EMPTY_HASH,
        saveTo: File? = null,
        connectionTest: Boolean = false
    ): NetResult {
        val request = S3Request(method, authority, basePath + path, query)
        val signature = SecretUse(KEY_IDS) { (accessKey, secretKey) ->
            val signer = S3Signer(accessKey.orEmpty(), secretKey.orEmpty(), region)
            Attachment(headers = signer.sign(request, payloadHash, clock()).headers)
        }
        return send(
            NetRequest(
                feature = NetFeature.SYNC,
                provider = "s3",
                endpoint = requireNotNull(Endpoint.userSupplied(url(path, S3Signer.encodeQuery(query)))),
                timeouts = timeouts,
                method = method,
                body = body,
                responseLimit = when {
                    connectionTest -> NetRequest.TEST_LIMIT
                    saveTo != null -> SNAPSHOT_LIMIT
                    else -> LIST_LIMIT
                },
                retryDelaysMillis = if (connectionTest) emptyList() else NetRequest.SYNC_RETRY_DELAYS,
                saveTo = saveTo,
                connectionTest = connectionTest,
                secrets = signature
            )
        )
    }

    companion object {
        private const val MAX_PAGES = 1000
        private const val NOT_FOUND = 404
        private val REDIRECTS = 300..399
        private val EMPTY_HASH = sha256Hex(ByteArray(0))
        private val KEY_IDS = listOf(SecretKeys.SyncS3AccessKey.KEY, SecretKeys.SyncS3SecretKey.KEY)

        fun create(config: S3Config, root: List<String>, send: Sender, clock: () -> Long): S3Store? {
            val endpoint = Endpoint.userSupplied(config.endpoint) ?: return null
            val plain = endpoint.address.substringBefore('?').substringBefore('#')
            val uri = URI(SecretBindings.bucketAddress(plain, config.bucket, config.pathStyle))
            val authority = uri.rawAuthority
            val bucketPath = if (config.pathStyle) "/${config.bucket}" else ""
            val basePath = uri.path.orEmpty().trimEnd('/')
            return S3Store(uri.scheme, authority, basePath, bucketPath, root, config.region, send, clock)
        }
    }
}

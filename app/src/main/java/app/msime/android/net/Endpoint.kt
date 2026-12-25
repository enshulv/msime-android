package app.msime.android.net

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

class Endpoint private constructor(internal val url: HttpUrl) {
    val host: String get() = url.host

    val address: String get() = url.toString()

    internal val isLoopback: Boolean get() = url.host in LOOPBACK

    override fun toString() = "Endpoint($host)"

    companion object {
        private val LOOPBACK = setOf("localhost", "127.0.0.1", "::1")

        fun builtIn(address: String): Endpoint? =
            address.toHttpUrlOrNull()?.let(::Endpoint)?.takeIf { it.url.isHttps || it.isLoopback }

        fun userSupplied(text: String): Endpoint? {
            val address = text.trim()
            if (address.isEmpty()) return null
            val complete = if ("://" in address) address else "https://$address"
            return complete.toHttpUrlOrNull()?.let(::Endpoint)
        }
    }
}
